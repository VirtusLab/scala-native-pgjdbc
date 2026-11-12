/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

enum SqlCommandType extends java.lang.Enum[SqlCommandType] {
  case BLANK, INSERT, UPDATE, DELETE, MOVE, SELECT, WITH, CREATE, ALTER
}
