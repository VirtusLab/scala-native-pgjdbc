package javax.transaction.xa

trait Xid {
  def getFormatId(): Int
  def getGlobalTransactionId(): Array[Byte]
  def getBranchQualifier(): Array[Byte]
}

object Xid {
  val MAXGTRIDSIZE: Int = 64
  val MAXBQUALSIZE: Int = 64
}
