package javax.naming

abstract class RefAddr(private val addrType: String)
    extends java.io.Serializable {
  def getType(): String = addrType
  def getContent(): AnyRef | Null
}
