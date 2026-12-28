/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msdtyp.FileTime
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileBasicInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.auth.NtlmAuthenticator
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/** SMB2/SMB3 access to one share. SMB1 is not spoken. */
class SmbFs private constructor(private val client: SMBClient, private val share: DiskShare) : RemoteFs {

    private inline fun <T> smb(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw NasException.from(e)
    }

    private fun path(p: String) = p.replace('/', '\\')

    override fun stat(path: String): RemoteStat? = try {
        val info = share.getFileInformation(path(path))
        RemoteStat(info.standardInformation.endOfFile, info.standardInformation.isDirectory)
    } catch (e: SMBApiException) {
        if (e.status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND || e.status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND) {
            null
        } else {
            throw NasException.from(e)
        }
    } catch (e: Exception) {
        throw NasException.from(e)
    }

    override fun list(path: String): List<RemoteEntry> = smb {
        share.list(path(path))
            .filter { it.fileName != "." && it.fileName != ".." }
            .map {
                val folder = it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                RemoteEntry(it.fileName, folder, it.endOfFile)
            }
    }

    override fun mkdir(path: String) = smb { share.mkdir(path(path)) }

    private fun openFile(path: String, access: AccessMask, disposition: SMB2CreateDisposition): SmbFile =
        share.openFile(
            path(path),
            EnumSet.of(access),
            null,
            SMB2ShareAccess.ALL,
            disposition,
            EnumSet.noneOf(SMB2CreateOptions::class.java),
        )

    override fun create(path: String): OutputStream = smb {
        val file = openFile(path, AccessMask.GENERIC_WRITE, SMB2CreateDisposition.FILE_CREATE)
        object : FilterOutputStream(file.outputStream) {
            override fun write(b: ByteArray, off: Int, len: Int) = smb { out.write(b, off, len) }
            override fun close() = smb {
                file.use {
                    out.close()
                    it.flush() // have the server commit the data before it is verified
                }
            }
        }
    }

    override fun open(path: String): InputStream = smb {
        val file = openFile(path, AccessMask.GENERIC_READ, SMB2CreateDisposition.FILE_OPEN)
        object : FilterInputStream(file.inputStream) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = smb { `in`.read(b, off, len) }
            override fun close() = smb { file.use { `in`.close() } }
        }
    }

    override fun rename(from: String, to: String, replace: Boolean) = smb {
        openFile(from, AccessMask.DELETE, SMB2CreateDisposition.FILE_OPEN).use { it.rename(path(to), replace) }
    }

    override fun delete(path: String) = smb { share.rm(path(path)) }

    override fun setModified(path: String, millis: Long) {
        runCatching {
            val keep = FileBasicInformation.DONT_SET
            share.setFileInformation(
                path(path),
                FileBasicInformation(keep, keep, FileTime.ofEpochMillis(millis), keep, 0),
            )
        }
    }

    override fun close() {
        runCatching { share.close() }
        runCatching { client.close() }
    }

    companion object {
        private const val TIMEOUT_SECONDS = 20L

        /** Blocking. Throws [NasException]. */
        fun connect(profile: NasProfile, password: String, timeoutSeconds: Long = TIMEOUT_SECONDS): SmbFs {
            val config = SmbConfig.builder()
                .withTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .withSoTimeout(timeoutSeconds * 3, TimeUnit.SECONDS)
                .withSecurityProvider(BCSecurityProvider())
                // Kerberos needs classes Android does not have.
                .withAuthenticators(NtlmAuthenticator.Factory())
                .build()
            val client = SMBClient(config)
            try {
                val session = client.connect(profile.host, profile.port).authenticate(
                    if (profile.user.isEmpty()) AuthenticationContext.guest()
                    else AuthenticationContext(profile.user, password.toCharArray(), profile.domain),
                )
                val share = session.connectShare(profile.share) as? DiskShare
                    ?: throw NasException(NasError.SHARE_NOT_FOUND)
                return SmbFs(client, share)
            } catch (e: Exception) {
                runCatching { client.close() }
                throw NasException.from(e)
            }
        }
    }
}

/**
 * The "Test Connection" check: signs in, opens the start folder and proves it can be written to.
 * Returns null when all is well. Blocking.
 */
fun testNas(connect: () -> RemoteFs, folder: String): NasException? = try {
    connect().use { fs ->
        if (folder.isNotEmpty() && fs.stat(folder)?.isDirectory != true) throw NasException(NasError.NOT_FOUND)
        val probe = joinPath(folder, ".shopdeck-test-${System.nanoTime()}.part")
        fs.create(probe).close()
        fs.delete(probe)
    }
    null
} catch (e: Exception) {
    NasException.from(e)
}
