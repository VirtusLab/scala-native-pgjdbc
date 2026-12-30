/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.common

/** Abstract class to denote classes which can write to a StringBuffer.
  */
private[common] abstract class StringWritable {

  /** Write the class information to the given StringBuffer.
    *
    * @param sb
    *   Where to write the data.
    * @return
    *   The same StringBuffer.
    */
  private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder

}
