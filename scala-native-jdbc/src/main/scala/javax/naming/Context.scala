/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

trait Context {
  def lookup(name: Name): AnyRef | Null
  def lookup(name: String): AnyRef | Null
}
