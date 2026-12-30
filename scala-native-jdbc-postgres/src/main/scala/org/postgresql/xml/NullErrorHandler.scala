/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xml

import org.xml.sax.{ErrorHandler, SAXParseException}

/** Error handler that silently suppresses all errors. */
class NullErrorHandler private () extends ErrorHandler {

  override def error(e: SAXParseException): Unit = ()

  override def fatalError(e: SAXParseException): Unit = ()

  override def warning(e: SAXParseException): Unit = ()
}

object NullErrorHandler {
  val INSTANCE: NullErrorHandler = new NullErrorHandler()
}
