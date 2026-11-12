/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

enum TransactionState extends java.lang.Enum[TransactionState] {
  case IDLE, OPEN, FAILED
}
