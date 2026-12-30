/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

class StringRefAddr(addrType: String, private val addr: String | Null)
    extends RefAddr(addrType) {
  override def getContent(): AnyRef | Null = addr
}
