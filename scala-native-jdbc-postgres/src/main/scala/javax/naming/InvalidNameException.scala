/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

/** JDK-shaped `javax.naming.InvalidNameException` for Scala Native (missing
  * from javalib).
  *
  * Thrown when a name does not conform to the syntax of a naming system, e.g.
  * by `javax.naming.ldap.LdapName` for a string that is not an RFC 2253
  * distinguished name.
  */
class InvalidNameException(explanation: String | Null)
    extends NamingException(explanation) {

  def this() = this(null)
}
