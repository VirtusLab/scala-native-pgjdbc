/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** Basic implementation of the StringWritable interface, that overrides the
  * toString() method.
  */
private[common] abstract class AbstractScramMessage extends StringWritable {

  /** String representation of the SCRAM message.
    */
  final override def toString(): String = {
    writeTo(new java.lang.StringBuilder(48)).toString()
  }

}
