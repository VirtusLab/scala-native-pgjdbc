/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

class NamingException(message: String | Null) extends Exception(message) {
  def this() = this(null)
}
