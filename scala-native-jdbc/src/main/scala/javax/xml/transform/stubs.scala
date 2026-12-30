/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform

trait Source {
  def setSystemId(systemId: String): Unit
  def getSystemId(): String
  def isEmpty(): Boolean = throw new UnsupportedOperationException()
}

trait Result {
  def setSystemId(systemId: String): Unit
  def getSystemId(): String
}

// The JDK's constructors and accessors that take a SourceLocator are left out.
class TransformerException(message: String, cause: Throwable) extends Exception(message, cause) {
  def this(message: String) = this(message, null)
  def this(e: Throwable) = this(e.toString, e)
  def getException(): Throwable = getCause()
}

trait ErrorListener {
  def warning(exception: TransformerException): Unit
  def error(exception: TransformerException): Unit
  def fatalError(exception: TransformerException): Unit
}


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
