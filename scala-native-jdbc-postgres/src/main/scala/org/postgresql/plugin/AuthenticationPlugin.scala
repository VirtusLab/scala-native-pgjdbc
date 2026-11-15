/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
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
