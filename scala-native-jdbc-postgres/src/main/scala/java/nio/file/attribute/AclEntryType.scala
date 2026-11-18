package java.nio.file.attribute

/** JDK-shaped `java.nio.file.attribute.AclEntryType` for Scala Native (missing from javalib): the
  * type of an ACL entry.
  */
enum AclEntryType extends java.lang.Enum[AclEntryType] {
  case ALLOW, DENY, AUDIT, ALARM
}
