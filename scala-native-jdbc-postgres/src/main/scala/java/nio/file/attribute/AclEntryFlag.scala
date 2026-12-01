/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.nio.file.attribute

/** JDK-shaped `java.nio.file.attribute.AclEntryFlag` for Scala Native (missing from javalib): the
  * inheritance flags of an ACL entry.
  */
enum AclEntryFlag extends java.lang.Enum[AclEntryFlag] {
  case FILE_INHERIT, DIRECTORY_INHERIT, NO_PROPAGATE_INHERIT, INHERIT_ONLY
}
