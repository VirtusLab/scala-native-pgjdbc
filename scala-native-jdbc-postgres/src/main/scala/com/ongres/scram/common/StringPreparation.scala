/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** StringPreparations enumerations to use in SCRAM.
  */
enum StringPreparation extends java.lang.Enum[StringPreparation] {

  /** Implementation of StringPreparation that performs no preparation. Non
    * US-ASCII characters will produce an exception.
    *
    * <p>Even though the <a
    * href="https://tools.ietf.org/html/rfc5802">[RFC5802]</a> is not very clear
    * about it, this implementation will normalize non-printable US-ASCII
    * characters similarly to what SASLprep does (i.e., removing them).
    */
  case NO_PREPARATION

  /** Implementation of StringPreparation that performs {@code SASLprep}
    * preparation. UTF-8 byte sequences that are prohibited by the SASLprep
    * algorithm will produce an exception.
    */
  case SASL_PREPARATION

  /** Implementation of StringPreparation that performs {@code SASLprep}
    * preparation for PostgreSQL.
    *
    * <blockquote>The SCRAM specification dictates that the password is also in
    * UTF-8, and is processed with the {@code SASLprep} algorithm. PostgreSQL,
    * however, does not require UTF-8 to be used for the password. When a user's
    * password is set, it is processed with SASLprep as if it was in UTF-8,
    * regardless of the actual encoding used. However, if it is not a legal
    * UTF-8 byte sequence, or it contains UTF-8 byte sequences that are
    * prohibited by the SASLprep algorithm, the raw password will be used
    * without SASLprep processing, instead of throwing an error. This allows the
    * password to be normalized when it is in UTF-8, but still allows a
    * non-UTF-8 password to be used, and doesn't require the system to know
    * which encoding the password is in.</blockquote>
    *
    * @see
    *   <a
    *   href="https://www.postgresql.org/docs/current/sasl-authentication.html">PostgreSQL
    *   SCRAM-SHA-256 Authentication</a>
    */
  case POSTGRESQL_PREPARATION

  /** Java declares `abstract char[] doNormalize(char[] value)` with one
    * constant-specific body per enum constant; Scala 3 enum cases cannot have
    * bodies, so the per-constant implementations are dispatched here by
    * matching on the constant.
    */
  private[common] def doNormalize(value: Array[Char]): Array[Char] = {
    this match {
      case NO_PREPARATION =>
        UsAsciiUtils.toPrintable(value)
      case SASL_PREPARATION =>
        ScramStringFormatting.SASL_PREP.prepareStored(value)
      case POSTGRESQL_PREPARATION =>
        try {
          ScramStringFormatting.SASL_PREP.prepareStored(value)
        } catch {
          case _: IllegalArgumentException =>
            // the raw password will be used without SASLprep processing
            value
        }
    }
  }

  /** Normalize acording the selected preparation.
    *
    * @param value
    *   array of chars to normalize
    * @return
    *   the normalized array of chars
    * @throws IllegalArgumentException
    *   if the string is null or empty
    */
  def normalize(value: Array[Char]): Array[Char] = {
    if (null == value || value.length == 0) {
      throw new IllegalArgumentException("Empty string for value")
    }

    val normalized = doNormalize(value)

    if (null == normalized || normalized.length == 0) {
      throw new IllegalArgumentException(
        "null or empty value after normalization"
      )
    }

    normalized
  }

}
