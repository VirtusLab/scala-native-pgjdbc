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
  val XA_RBBASE: Int = 100
  val XA_RBROLLBACK: Int = XA_RBBASE
  val XA_RBCOMMFAIL: Int = XA_RBBASE + 1
  val XA_RBDEADLOCK: Int = XA_RBBASE + 2
  val XA_RBINTEGRITY: Int = XA_RBBASE + 3
  val XA_RBOTHER: Int = XA_RBBASE + 4
  val XA_RBPROTO: Int = XA_RBBASE + 5
  val XA_RBTIMEOUT: Int = XA_RBBASE + 6
  val XA_RBTRANSIENT: Int = XA_RBBASE + 7
  val XA_RBEND: Int = XA_RBTRANSIENT

  // Heuristic completion
  val XA_NOMIGRATE: Int = 9
  val XA_HEURHAZ: Int = 8
  val XA_HEURCOM: Int = 7
  val XA_HEURRB: Int = 6
  val XA_HEURMIX: Int = 5
  val XA_RETRY: Int = 4
  val XA_RDONLY: Int = 3

  // XA errors
  val XAER_ASYNC: Int = -2
  val XAER_RMERR: Int = -3
  val XAER_NOTA: Int = -4
  val XAER_INVAL: Int = -5
  val XAER_PROTO: Int = -6
  val XAER_RMFAIL: Int = -7
  val XAER_DUPID: Int = -8
  val XAER_OUTSIDE: Int = -9
}
