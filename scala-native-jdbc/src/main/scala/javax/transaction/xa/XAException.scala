/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.transaction.xa

class XAException(message: String) extends Exception(message) {
  var errorCode: Int = 0

  def this() = this(null: String)

  def this(errorCode: Int) = {
    this(null: String)
    this.errorCode = errorCode
  }
}

object XAException {
  // Rollback error codes
  final val XA_RBBASE = 100
  final val XA_RBROLLBACK = XA_RBBASE
  final val XA_RBCOMMFAIL = XA_RBBASE + 1
  final val XA_RBDEADLOCK = XA_RBBASE + 2
  final val XA_RBINTEGRITY = XA_RBBASE + 3
  final val XA_RBOTHER = XA_RBBASE + 4
  final val XA_RBPROTO = XA_RBBASE + 5
  final val XA_RBTIMEOUT = XA_RBBASE + 6
  final val XA_RBTRANSIENT = XA_RBBASE + 7
  final val XA_RBEND = XA_RBTRANSIENT

  // Heuristic completion
  final val XA_NOMIGRATE = 9
  final val XA_HEURHAZ = 8
  final val XA_HEURCOM = 7
  final val XA_HEURRB = 6
  final val XA_HEURMIX = 5
  final val XA_RETRY = 4
  final val XA_RDONLY = 3

  // XA errors
  final val XAER_ASYNC = -2
  final val XAER_RMERR = -3
  final val XAER_NOTA = -4
  final val XAER_INVAL = -5
  final val XAER_PROTO = -6
  final val XAER_RMFAIL = -7
  final val XAER_DUPID = -8
  final val XAER_OUTSIDE = -9
}
