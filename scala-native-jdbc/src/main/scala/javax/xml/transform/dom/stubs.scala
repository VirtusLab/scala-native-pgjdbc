/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.dom

import javax.xml.transform.{Source, Result}

class DOMSource(node: org.w3c.dom.Node) extends Source {
  def this() = this(null)
}
class DOMResult extends Result
