package javax.naming

trait Referenceable {
  @throws[NamingException]
  def getReference(): Reference
}
