package javax.xml.transform

trait Source
trait Result
trait ErrorListener

abstract class Transformer {
  def transform(xmlSource: Source, outputTarget: Result): Unit
  def setErrorListener(listener: ErrorListener): Unit
}

abstract class TransformerFactory {
  def newTransformer(): Transformer
}

object TransformerFactory {
  def newInstance(): TransformerFactory =
    throw new UnsupportedOperationException(
      "XML transforms not supported on Scala Native"
    )
}
