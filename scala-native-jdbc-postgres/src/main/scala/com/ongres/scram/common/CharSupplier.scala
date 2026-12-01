/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** Represents an attribute (a key name) that is represented by a single char.
  */
private[common] trait CharSupplier {

  /** Return the char used to represent this attribute.
    *
    * @return
    *   The character of the attribute
    */
  def getChar(): Char

}
