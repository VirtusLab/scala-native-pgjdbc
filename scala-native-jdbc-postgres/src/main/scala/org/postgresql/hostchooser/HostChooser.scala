/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.hostchooser

import java.util.Iterator

/** Lists connections in preferred order.
  */
trait HostChooser extends java.lang.Iterable[CandidateHost] {

  /** Lists connection hosts in preferred order.
    *
    * @return
    *   connection hosts in preferred order.
    */
  override def iterator(): Iterator[CandidateHost]
}
