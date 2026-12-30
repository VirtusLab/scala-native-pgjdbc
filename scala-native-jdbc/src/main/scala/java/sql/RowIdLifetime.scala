/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

enum RowIdLifetime extends Enum[RowIdLifetime] {
  case ROWID_UNSUPPORTED, ROWID_VALID_OTHER, ROWID_VALID_SESSION,
    ROWID_VALID_TRANSACTION, ROWID_VALID_FOREVER
}
