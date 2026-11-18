/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
