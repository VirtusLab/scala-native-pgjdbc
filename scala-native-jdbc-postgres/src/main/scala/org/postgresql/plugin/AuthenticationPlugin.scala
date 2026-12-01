/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.plugin

import org.postgresql.util.PSQLException

// Reflective instantiation: the authenticationPluginClassName property names an implementation that
// org.postgresql.util.ObjectFactory instantiates; the annotation covers all implementations.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
trait AuthenticationPlugin {
  @throws[PSQLException]
  def getPassword(`type`: AuthenticationRequestType): Array[Char] | Null
}
