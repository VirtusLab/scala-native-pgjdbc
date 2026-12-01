/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.transaction.xa

trait Xid {
  def getFormatId(): Int
  def getGlobalTransactionId(): Array[Byte]
  def getBranchQualifier(): Array[Byte]
}

object Xid {
  final val MAXGTRIDSIZE = 64
  final val MAXBQUALSIZE = 64
}
