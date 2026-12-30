/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

class SqlCommand private (
    commandType: SqlCommandType,
    parsedSQLhasRETURNINGKeyword: Boolean,
    valuesBraceOpenPosition: Int,
    valuesBraceClosePosition: Int
) {

  def isBatchedReWriteCompatible(): Boolean =
    valuesBraceOpenPosition >= 0

  def getBatchRewriteValuesBraceOpenPosition(): Int =
    valuesBraceOpenPosition

  def getBatchRewriteValuesBraceClosePosition(): Int =
    valuesBraceClosePosition

  def getType(): SqlCommandType =
    commandType

  def isReturningKeywordPresent(): Boolean =
    parsedSQLhasRETURNINGKeyword

  def returnsRows(): Boolean =
    parsedSQLhasRETURNINGKeyword || commandType == SqlCommandType.SELECT || commandType == SqlCommandType.WITH
}

object SqlCommand {
  val BLANK: SqlCommand = createStatementTypeInfo(SqlCommandType.BLANK)

  def createStatementTypeInfo(
      `type`: SqlCommandType,
      isBatchedReWritePropertyConfigured: Boolean,
      valuesBraceOpenPosition: Int,
      valuesBraceClosePosition: Int,
      isRETURNINGkeywordPresent: Boolean,
      priorQueryCount: Int
  ): SqlCommand = {
    val batchedReWriteCompatible =
      (`type` == SqlCommandType.INSERT) && isBatchedReWritePropertyConfigured &&
        valuesBraceOpenPosition >= 0 && valuesBraceClosePosition > valuesBraceOpenPosition &&
        !isRETURNINGkeywordPresent && priorQueryCount == 0
    new SqlCommand(
      `type`,
      isRETURNINGkeywordPresent,
      if (batchedReWriteCompatible) valuesBraceOpenPosition else -1,
      if (batchedReWriteCompatible) valuesBraceClosePosition else -1
    )
  }

  def createStatementTypeInfo(`type`: SqlCommandType): SqlCommand =
    new SqlCommand(`type`, false, -1, -1)

  def createStatementTypeInfo(
      `type`: SqlCommandType,
      isRETURNINGkeywordPresent: Boolean
  ): SqlCommand =
    new SqlCommand(`type`, isRETURNINGkeywordPresent, -1, -1)
}
