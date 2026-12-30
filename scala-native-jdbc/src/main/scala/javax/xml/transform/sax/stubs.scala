/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.sax

import javax.xml.transform.{Source, Result}

class SAXSource extends Source {
  private var systemId: String = null
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  override def getSystemId(): String = systemId
}

class SAXResult extends Result {
  private var systemId: String = null
  override def setSystemId(systemId: String): Unit = this.systemId = systemId
  override def getSystemId(): String = systemId
}
