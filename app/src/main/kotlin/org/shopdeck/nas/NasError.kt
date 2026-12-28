/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.nas

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException

enum class NasError(val message: String) {
    AUTH("Sign-in failed. Check the user name, password and domain."),
    UNREACHABLE("Cannot reach the NAS. Check the address, and that this device is on the same network."),
    SHARE_NOT_FOUND("The NAS has no share with that name."),
    ACCESS_DENIED("Permission denied for this share or folder."),
    NOT_FOUND("That folder does not exist in the share."),
    DISK_FULL("The NAS is out of space."),
    OTHER("The NAS reported an error."),
}

class NasException(val error: NasError, cause: Throwable? = null, detail: String? = null) :
    IOException(detail ?: error.message, cause) {
    companion object {
        /** Turns whatever the SMB library threw into something that can be shown. */
        fun from(e: Throwable): NasException {
            val causes = generateSequence(e) { it.cause }.take(10).toList()
            causes.filterIsInstance<NasException>().firstOrNull()?.let { return it }
            causes.filterIsInstance<SMBApiException>().firstOrNull()?.let { return NasException(of(it.status), e) }
            val offline = causes.any {
                it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
                    it is SocketTimeoutException || it is SocketException || it is TimeoutException ||
                    it.javaClass.simpleName == "TransportException"
            }
            if (offline) return NasException(NasError.UNREACHABLE, e)
            return NasException(NasError.OTHER, e, "${NasError.OTHER.message} ${causes.last().message.orEmpty()}".trim())
        }

        private fun of(status: NtStatus): NasError = when (status) {
            NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_PASSWORD_EXPIRED, NtStatus.STATUS_ACCOUNT_DISABLED,
            -> NasError.AUTH
            NtStatus.STATUS_ACCESS_DENIED -> NasError.ACCESS_DENIED
            NtStatus.STATUS_BAD_NETWORK_NAME -> NasError.SHARE_NOT_FOUND
            NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND -> NasError.NOT_FOUND
            NtStatus.STATUS_DISK_FULL -> NasError.DISK_FULL
            NtStatus.STATUS_CONNECTION_DISCONNECTED, NtStatus.STATUS_CONNECTION_RESET -> NasError.UNREACHABLE
            else -> NasError.OTHER
        }
    }
}
