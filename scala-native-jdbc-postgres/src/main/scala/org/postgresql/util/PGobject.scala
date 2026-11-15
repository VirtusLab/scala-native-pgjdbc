/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.Serializable
import java.sql.SQLException

/** PGobject is a class used to describe unknown types. An unknown type is any
  * type that is unknown by JDBC Standards.
  */
// Scala Native: no Class.getDeclaredConstructor/Class.forName. PgConnection.getObject and
// addDataType(String, String) find PGobject subclasses through Scala Native's
// reflective-instantiation registry, which this annotation enables for PGobject and all subclasses.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
class PGobject extends Serializable with Cloneable {
  protected var `type`: String | Null = null
  protected var value: String | Null = null

  /** This method sets the type of this object.
    *
    * It should not be extended by subclasses, hence it is final.
    */
  final def setType(`type`: String): Unit =
    this.`type` = `type`

  /** This method sets the value of this object. It must be overridden.
    */
  @throws[SQLException]
  def setValue(value: String | Null): Unit =
    this.value = value

  /** As this cannot change during the life of the object, it's final.
    */
  final def getType(): String =
    castNonNull(
      `type`,
      "PGobject#type is uninitialized. Please call setType(String)"
    )

  /** This must be overridden, to return the value of the object, in the form
    * required by org.postgresql.
    */
  def getValue(): String | Null = value

  /** Returns true if the current object wraps `null` value.
    */
  def isNull(): Boolean = getValue() == null

  override def equals(obj: Any): Boolean = obj match {
    case pg: PGobject =>
      val otherValue = pg.getValue()
      if (otherValue == null) getValue() == null
      else otherValue.equals(getValue())
    case _ => false
  }

  override def clone(): AnyRef = super.clone()

  override def toString(): String = {
    val v = getValue()
    if (v == null) null.asInstanceOf[String] else v
  }

  override def hashCode(): Int = {
    val v = getValue()
    if (v != null) v.hashCode() else 0
  }
}

object PGobject {
  protected def equals(a: AnyRef | Null, b: AnyRef | Null): Boolean =
    (a eq b) || (a != null && a.equals(b))
}
