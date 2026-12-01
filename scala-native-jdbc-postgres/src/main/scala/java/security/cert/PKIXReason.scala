/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

/** JDK-shaped `java.security.cert.PKIXReason` for Scala Native (missing from javalib): the
  * PKIX-specific reasons a certification path is invalid.
  */
enum PKIXReason extends java.lang.Enum[PKIXReason] with CertPathValidatorException.Reason {
  case NAME_CHAINING, INVALID_KEY_USAGE, INVALID_POLICY, NO_TRUST_ANCHOR, UNRECOGNIZED_CRIT_EXT,
    NOT_CA_CERT, PATH_TOO_LONG, INVALID_NAME
}
