/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.security.cert

/** JDK-shaped `java.security.cert.X509Extension` for Scala Native (missing from javalib): access to
  * the extensions of an X.509 certificate.
  */
trait X509Extension {

  /** True when a critical extension is present that the implementation does not process. */
  def hasUnsupportedCriticalExtension(): Boolean

  /** The OIDs of the critical extensions, or null when there are no extensions. */
  def getCriticalExtensionOIDs(): java.util.Set[String]

  /** The OIDs of the non-critical extensions, or null when there are no extensions. */
  def getNonCriticalExtensionOIDs(): java.util.Set[String]

  /** The DER-encoded OCTET STRING holding the extension's value, or null if absent. */
  def getExtensionValue(oid: String): Array[Byte]
}
