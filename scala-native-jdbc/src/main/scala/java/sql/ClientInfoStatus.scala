/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

enum ClientInfoStatus extends Enum[ClientInfoStatus] {
  case REASON_UNKNOWN, REASON_UNKNOWN_PROPERTY, REASON_VALUE_INVALID,
    REASON_VALUE_TRUNCATED
}
