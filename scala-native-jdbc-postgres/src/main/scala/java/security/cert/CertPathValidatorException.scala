/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

import java.security.GeneralSecurityException

/** JDK-shaped `java.security.cert.CertPathValidatorException` for Scala Native (missing from
  * javalib).
  *
  * A problem found while validating a certification path, with the index of the failing
  * certificate and a [[CertPathValidatorException.Reason]]. pgjdbc's `SslTest` looks for one with
  * reason `NO_TRUST_ANCHOR` in the cause chain when the server's root is not trusted.
  */
class CertPathValidatorException(
    msg: String,
    cause: Throwable,
    certPath: CertPath,
    index: Int,
    reason: CertPathValidatorException.Reason
) extends GeneralSecurityException(msg, cause) {

  if (certPath == null && index != -1)
    throw new IllegalArgumentException()
  if (index < -1 || (certPath != null && index >= certPath.getCertificates().size()))
    throw new IndexOutOfBoundsException()
  if (reason == null) throw new NullPointerException("reason can't be null")

  def this(msg: String, cause: Throwable, certPath: CertPath, index: Int) =
    this(msg, cause, certPath, index, CertPathValidatorException.BasicReason.UNSPECIFIED)
  def this(msg: String, cause: Throwable) = this(msg, cause, null, -1)
  def this(msg: String) = this(msg, null)
  def this(cause: Throwable) = this(if (cause == null) null else cause.toString, cause)
  def this() = this(null: String, null: Throwable)

  /** The certification path that was being validated when the exception was thrown, or null. */
  def getCertPath(): CertPath = certPath

  /** The index of the certificate in the path that caused the exception, or -1. */
  def getIndex(): Int = index

  /** The reason the validation failed. */
  def getReason(): CertPathValidatorException.Reason = reason
}

object CertPathValidatorException {

  /** The reason a validation algorithm failed. */
  trait Reason extends java.io.Serializable

  /** Reasons that apply to any kind of certification path. */
  enum BasicReason extends java.lang.Enum[BasicReason] with Reason {
    case UNSPECIFIED, EXPIRED, NOT_YET_VALID, REVOKED, UNDETERMINED_REVOCATION_STATUS,
      INVALID_SIGNATURE, ALGORITHM_CONSTRAINED
  }
}
