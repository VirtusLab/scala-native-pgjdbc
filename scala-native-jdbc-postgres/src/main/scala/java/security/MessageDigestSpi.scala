/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.security

import java.nio.ByteBuffer

import org.postgresql.internal.openssl.OpenSsl

/** JDK-shaped `java.security.MessageDigestSpi` for Scala Native (missing from
  * javalib). The service provider interface behind [[MessageDigest]].
  */
abstract class MessageDigestSpi {

  /** The digest length in bytes, or 0 if not supported by the implementation.
    */
  protected def engineGetDigestLength(): Int = 0

  protected def engineUpdate(input: Byte): Unit

  protected def engineUpdate(input: Array[Byte], offset: Int, len: Int): Unit

  /** Updates using the remaining bytes of `input`, from position to limit; the
    * position is advanced to the limit.
    */
  protected def engineUpdate(input: ByteBuffer): Unit =
    OpenSsl.feed(input, (b, off, len) => engineUpdate(b, off, len))

  /** Completes the hash computation; the engine is reset afterwards. */
  protected def engineDigest(): Array[Byte]

  /** Completes the hash computation into `buf`; the engine is reset afterwards.
    */
  @throws[DigestException]
  protected def engineDigest(buf: Array[Byte], offset: Int, len: Int): Int = {
    val digest = engineDigest()
    if (len < digest.length) {
      throw new DigestException("partial digests not returned")
    }
    if (buf.length - offset < digest.length) {
      throw new DigestException(
        "insufficient space in the output buffer to store the digest"
      )
    }
    System.arraycopy(digest, 0, buf, offset, digest.length)
    digest.length
  }

  protected def engineReset(): Unit

  /** Returns a clone if the implementation is cloneable. */
  @throws[CloneNotSupportedException]
  override def clone(): AnyRef =
    if (this.isInstanceOf[Cloneable]) super.clone()
    else throw new CloneNotSupportedException()
}
