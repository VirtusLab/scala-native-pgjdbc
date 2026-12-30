/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.transaction.xa

trait XAResource {
  @throws[XAException]
  def commit(xid: Xid, onePhase: Boolean): Unit

  @throws[XAException]
  def end(xid: Xid, flags: Int): Unit

  @throws[XAException]
  def forget(xid: Xid): Unit

  @throws[XAException]
  def getTransactionTimeout(): Int

  @throws[XAException]
  def isSameRM(xares: XAResource): Boolean

  @throws[XAException]
  def prepare(xid: Xid): Int

  @throws[XAException]
  def recover(flag: Int): Array[Xid]

  @throws[XAException]
  def rollback(xid: Xid): Unit

  @throws[XAException]
  def setTransactionTimeout(seconds: Int): Boolean

  @throws[XAException]
  def start(xid: Xid, flags: Int): Unit
}

object XAResource {
  final val TMNOFLAGS = 0
  final val TMJOIN = 0x200000
  final val TMENDRSCAN = 0x800000
  final val TMSTARTRSCAN = 0x1000000
  final val TMSUSPEND = 0x2000000
  final val TMRESUME = 0x8000000
  final val TMSUCCESS = 0x4000000
  final val TMFAIL = 0x20000000
  final val TMONEPHASE = 0x40000000

  final val XA_RDONLY = 0x3
  final val XA_OK = 0
}
