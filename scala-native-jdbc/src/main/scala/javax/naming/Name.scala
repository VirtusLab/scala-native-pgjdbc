/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

trait Name extends Cloneable with java.io.Serializable with Comparable[AnyRef] {
  def size(): Int
  def isEmpty(): Boolean
  def get(posn: Int): String
}
