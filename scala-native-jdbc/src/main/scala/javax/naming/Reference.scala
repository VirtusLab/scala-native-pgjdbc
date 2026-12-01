/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

import java.util.{Vector, Enumeration}

class Reference(
    private var className: String,
    private var classFactory: String | Null,
    private var classFactoryLocation: String | Null
) extends Cloneable
    with java.io.Serializable {

  private val addrs = new Vector[RefAddr]()

  def this(className: String) = this(className, null, null)

  def getClassName(): String = className

  def getFactoryClassName(): String | Null = classFactory

  def getFactoryClassLocation(): String | Null = classFactoryLocation

  def get(addrType: String): RefAddr | Null = {
    var i = 0
    while (i < addrs.size()) {
      val addr = addrs.elementAt(i)
      if (addr.getType() == addrType) return addr
      i += 1
    }
    null
  }

  def add(addr: RefAddr): Unit = addrs.addElement(addr)

  def size(): Int = addrs.size()
}
