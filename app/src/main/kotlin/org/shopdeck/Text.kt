/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck

/** "1 file", "2 files". Pass [noun] capitalised where it goes on a button or header. */
fun plural(count: Int, noun: String): String = "$count $noun" + if (count == 1) "" else "s"

/** Ends a message from elsewhere with a full stop, if it has no closing punctuation. */
fun String.asSentence(): String = if (isEmpty() || last() in ".!?…") this else "$this."
