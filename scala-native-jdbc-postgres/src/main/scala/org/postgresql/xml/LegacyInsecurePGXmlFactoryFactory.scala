/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xml

import org.xml.sax.{SAXException, XMLReader}

import javax.xml.parsers.{DocumentBuilder, ParserConfigurationException}
import javax.xml.stream.{XMLInputFactory, XMLOutputFactory}
import javax.xml.transform.TransformerFactory
import javax.xml.transform.sax.SAXTransformerFactory

/** Legacy insecure XML factory stub. In pgjdbc this provides XML factories
  * without the secure-processing feature enabled (for backward compatibility).
  * In the Scala Native reimplementation, XML factories are not supported --
  * this class is a stub that preserves the original API surface and throws to
  * surface any accidental usage.
  */
class LegacyInsecurePGXmlFactoryFactory private () extends PGXmlFactoryFactory {

  @throws[ParserConfigurationException]
  override def newDocumentBuilder(): DocumentBuilder =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )

  override def newTransformerFactory(): TransformerFactory =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )

  override def newSAXTransformerFactory(): SAXTransformerFactory =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )

  override def newXMLInputFactory(): XMLInputFactory =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )

  override def newXMLOutputFactory(): XMLOutputFactory =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )

  @throws[SAXException]
  override def createXMLReader(): XMLReader =
    throw new UnsupportedOperationException(
      "LegacyInsecurePGXmlFactoryFactory not supported on Scala Native"
    )
}

object LegacyInsecurePGXmlFactoryFactory {
  val INSTANCE: LegacyInsecurePGXmlFactoryFactory =
    new LegacyInsecurePGXmlFactoryFactory()
}
