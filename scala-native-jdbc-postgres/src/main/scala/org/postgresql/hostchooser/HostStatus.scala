/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.hostchooser

enum HostStatus extends java.lang.Enum[HostStatus] {
  case ConnectFail, ConnectOK, Primary, Secondary
}
