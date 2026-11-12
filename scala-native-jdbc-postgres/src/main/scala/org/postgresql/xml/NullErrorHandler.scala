/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.xml

import org.xml.sax.{ErrorHandler, SAXParseException}

/** Error handler stub. In pgjdbc this silently suppresses all XML parse errors.
  * In the Scala Native reimplementation, XML factories are not supported --
  * this class is a stub that preserves the original API surface and throws to
  * surface any accidental usage.
  */
class NullErrorHandler private () extends ErrorHandler {

  override def error(e: SAXParseException): Unit =
    throw new UnsupportedOperationException(
      "NullErrorHandler not supported on Scala Native"
    )

  override def fatalError(e: SAXParseException): Unit =
    throw new UnsupportedOperationException(
      "NullErrorHandler not supported on Scala Native"
    )

  override def warning(e: SAXParseException): Unit =
    throw new UnsupportedOperationException(
      "NullErrorHandler not supported on Scala Native"
    )
}

object NullErrorHandler {
  val INSTANCE: NullErrorHandler = new NullErrorHandler()
}
