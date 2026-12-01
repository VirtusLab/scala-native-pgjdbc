/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

class MissingResourceException(message: String, className: String, key: String)
    extends RuntimeException(message) {
  def getClassName(): String = className
  def getKey(): String = key
}
