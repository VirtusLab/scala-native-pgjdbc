/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

/** Usage restrictions of a pseudo or hidden column (`DatabaseMetaData.getPseudoColumns`). */
enum PseudoColumnUsage extends Enum[PseudoColumnUsage] {
  case SELECT_LIST_ONLY, WHERE_CLAUSE_ONLY, NO_USAGE_RESTRICTIONS, USAGE_UNKNOWN
}
