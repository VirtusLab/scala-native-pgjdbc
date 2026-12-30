/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming

trait Referenceable {
  @throws[NamingException]
  def getReference(): Reference
}
