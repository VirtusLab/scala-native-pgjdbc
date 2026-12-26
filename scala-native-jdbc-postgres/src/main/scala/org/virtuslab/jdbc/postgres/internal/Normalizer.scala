/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package org.virtuslab.jdbc.postgres.internal

import java.nio.charset.StandardCharsets

import scala.scalanative.libc.stdlib
import scala.scalanative.unsafe._

/** The JDK's `java.text.Normalizer`, over the bundled utf8proc (resources/scala-native/utf8proc). The driver
  * (SASLprep, `IDN`, `X500Principal`) calls this instead of `java.text.Normalizer`.
  *
  * Users' builds get `java.text.Normalizer` from scala-java-locales, which links a system `libutf8proc`. That
  * version passes a NUL-terminated string to `utf8proc_NFKC`, so it drops everything after U+0000. It
  * also UTF-8-encodes CharBuffers with a REPORT encoder, so an unpaired surrogate throws
  * `MalformedInputException`. The JDK keeps both: U+0000 is a normal code point, and an unpaired
  * surrogate passes through unchanged. SASLprep relies on that to reject them with an
  * `IllegalArgumentException`.
  *
  * This version calls `utf8proc_map` with an explicit length, so NUL is kept. It splits the input at
  * unpaired surrogates and copies them through unchanged. That split is exact: an unpaired surrogate
  * has canonical combining class 0, has no decomposition and is part of no composition.
  */
// TODO: fix upstream when proven correct (upstream-issues/README.md 8.2: scala-java-locales' Normalizer)
object Normalizer {

  enum Form extends java.lang.Enum[Form]:
    case NFC, NFD, NFKC, NFKD

  def normalize(src: CharSequence, form: Form): String = {
    if (src == null || form == null) throw new NullPointerException
    val s = src.toString
    if (isAscii(s)) s // ASCII is invariant under all four forms
    else {
      val options = form match {
        case Form.NFC  => Utf8proc.STABLE | Utf8proc.COMPOSE
        case Form.NFD  => Utf8proc.STABLE | Utf8proc.DECOMPOSE
        case Form.NFKC => Utf8proc.STABLE | Utf8proc.COMPOSE | Utf8proc.COMPAT
        case Form.NFKD => Utf8proc.STABLE | Utf8proc.DECOMPOSE | Utf8proc.COMPAT
      }
      val out = new java.lang.StringBuilder(s.length)
      var start = 0
      var i = 0
      val n = s.length
      while (i < n) {
        val c = s.charAt(i)
        if (Character.isHighSurrogate(c) && i + 1 < n && Character.isLowSurrogate(s.charAt(i + 1))) {
          i += 2
        } else if (Character.isSurrogate(c)) {
          // unpaired surrogate: normalize the segment before it, copy it through
          if (start < i) out.append(mapSegment(s.substring(start, i), options))
          out.append(c)
          i += 1
          start = i
        } else {
          i += 1
        }
      }
      if (start < n) out.append(mapSegment(s.substring(start, n), options))
      out.toString
    }
  }

  def isNormalized(src: CharSequence, form: Form): Boolean =
    normalize(src, form).contentEquals(src)

  private def isAscii(s: String): Boolean = {
    var i = 0
    while (i < s.length) {
      if (s.charAt(i) >= 0x80) return false
      i += 1
    }
    true
  }

  /** Normalizes well-formed UTF-16 text (no unpaired surrogates). */
  private def mapSegment(segment: String, options: Int): String = {
    val bytes = segment.getBytes(StandardCharsets.UTF_8)
    val dst = stackalloc[Ptr[Byte]]()
    val len = Zone.acquire { implicit z =>
      val buf = alloc[Byte](bytes.length.max(1))
      var k = 0
      while (k < bytes.length) { buf(k) = bytes(k); k += 1 }
      Utf8proc.utf8proc_map(buf, bytes.length.toSize, dst, options).toLong
    }
    if (len < 0) {
      if (len == Utf8proc.ERROR_NOMEM) throw new OutOfMemoryError("utf8proc_map")
      throw new IllegalArgumentException("utf8proc_map failed with error " + len)
    }
    val p = !dst
    try {
      val res = new Array[Byte](len.toInt)
      var k = 0
      while (k < res.length) { res(k) = p(k); k += 1 }
      new String(res, StandardCharsets.UTF_8)
    } finally stdlib.free(p)
  }
}

private object Utf8proc {
  final val STABLE = 1 << 1
  final val COMPAT = 1 << 2
  final val COMPOSE = 1 << 3
  final val DECOMPOSE = 1 << 4
  final val ERROR_NOMEM = -1L

  def utf8proc_map(str: Ptr[Byte], strlen: CSSize, dstptr: Ptr[Ptr[Byte]], options: CInt): CSSize =
    Utf8procC.utf8proc_map(str, strlen, dstptr, options)
}

@extern
private object Utf8procC {
  // utf8proc_ssize_t is ptrdiff_t on non-Windows targets
  def utf8proc_map(str: Ptr[Byte], strlen: CSSize, dstptr: Ptr[Ptr[Byte]], options: CInt): CSSize =
    extern
}
