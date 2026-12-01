/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

/** `java.util.EventObject` for Scala Native, whose javalib (checked 0.5.12) does not have it although
  * `javax.sql.ConnectionEvent` and `javax.sql.StatementEvent` extend it (pgjdbc's `PGPooledConnection`
  * fires them; `PGObjectFactory` reaches it through `PGPoolingDataSource`). Written from the Java SE 17
  * API specification, not from JDK sources: the root class of event state objects, holding the object
  * on which the event occurred.
  *
  * @param source
  *   the object on which the event initially occurred; `null` throws `IllegalArgumentException`
  */
class EventObject(source0: Object) extends java.io.Serializable:
  if source0 == null then throw new IllegalArgumentException("null source")

  /** The object on which the event initially occurred. */
  @transient protected var source: Object = source0

  /** The object on which the event initially occurred. */
  def getSource(): Object = source

  /** The runtime class name followed by `[source=<source>]`. */
  override def toString(): String = getClass().getName() + "[source=" + source + "]"
