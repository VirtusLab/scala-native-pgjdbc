/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

trait Wrapper {
  def unwrap[T](iface: Class[T]): T
  def isWrapperFor(iface: Class[?]): Boolean
}
