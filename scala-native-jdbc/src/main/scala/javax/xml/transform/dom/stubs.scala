/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.dom

import javax.xml.transform.{Source, Result}

class DOMSource(private var node: org.w3c.dom.Node) extends Source {
  def this() = this(null)
  def setNode(node: org.w3c.dom.Node): Unit = this.node = node
  def getNode(): org.w3c.dom.Node = node
  private var systemId: String = null
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  override def getSystemId(): String = systemId
}

class DOMResult(private var node: org.w3c.dom.Node) extends Result {
  def this() = this(null)
  def setNode(node: org.w3c.dom.Node): Unit = this.node = node
  def getNode(): org.w3c.dom.Node = node
  private var systemId: String = null
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  override def getSystemId(): String = systemId
}
