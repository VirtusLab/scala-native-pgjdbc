/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.nio.file.attribute

/** JDK-shaped `java.nio.file.attribute.AclEntryPermission` for Scala Native (missing from javalib):
  * the permissions of an ACL entry. Declared so that pgjdbc's Windows key-file check
  * (`BaseX509KeyManager`) links; javalib has no ACL file attribute view on POSIX systems, so it is
  * never reached there.
  */
enum AclEntryPermission extends java.lang.Enum[AclEntryPermission] {
  case READ_DATA, WRITE_DATA, APPEND_DATA, READ_NAMED_ATTRS, WRITE_NAMED_ATTRS, EXECUTE,
    DELETE_CHILD, READ_ATTRIBUTES, WRITE_ATTRIBUTES, DELETE, READ_ACL, WRITE_ACL, WRITE_OWNER,
    SYNCHRONIZE
}

object AclEntryPermission {
  final val LIST_DIRECTORY: AclEntryPermission = AclEntryPermission.READ_DATA
  final val ADD_FILE: AclEntryPermission = AclEntryPermission.WRITE_DATA
  final val ADD_SUBDIRECTORY: AclEntryPermission = AclEntryPermission.APPEND_DATA
}
