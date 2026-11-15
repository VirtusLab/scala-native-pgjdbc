/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.xml

import org.xml.sax.{SAXException, XMLReader}
import javax.xml.parsers.{DocumentBuilder, ParserConfigurationException}
import javax.xml.stream.{XMLInputFactory, XMLOutputFactory}
import javax.xml.transform.TransformerFactory
import javax.xml.transform.sax.SAXTransformerFactory

// Scala Native: lets PgConnection instantiate a configured xmlFactoryFactory class reflectively.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
trait PGXmlFactoryFactory {

  @throws[ParserConfigurationException]
  def newDocumentBuilder(): DocumentBuilder

  def newTransformerFactory(): TransformerFactory

  def newSAXTransformerFactory(): SAXTransformerFactory

  def newXMLInputFactory(): XMLInputFactory

  def newXMLOutputFactory(): XMLOutputFactory

  @throws[SAXException]
  def createXMLReader(): XMLReader
}
