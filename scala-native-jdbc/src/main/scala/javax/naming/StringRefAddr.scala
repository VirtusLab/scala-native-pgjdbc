package javax.naming

class StringRefAddr(addrType: String, private val addr: String | Null)
    extends RefAddr(addrType) {
  override def getContent(): AnyRef | Null = addr
}
