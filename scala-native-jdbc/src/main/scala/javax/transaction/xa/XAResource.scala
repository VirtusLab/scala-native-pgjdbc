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
  val TMNOFLAGS: Int = 0
  val TMJOIN: Int = 0x200000
  val TMENDRSCAN: Int = 0x800000
  val TMSTARTRSCAN: Int = 0x1000000
  val TMSUSPEND: Int = 0x2000000
  val TMRESUME: Int = 0x8000000
  val TMSUCCESS: Int = 0x4000000
  val TMFAIL: Int = 0x20000000
  val TMONEPHASE: Int = 0x40000000

  val XA_RDONLY: Int = 0x3
  val XA_OK: Int = 0
}
