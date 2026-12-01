/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.Serializable
import java.sql.SQLException

/**
 * PGobject is a class used to describe unknown types An unknown type is any type that is unknown by
 * JDBC Standards.
 */
// Scala Native: no Class.getDeclaredConstructor/Class.forName. PgConnection.getObject and
// addDataType(String, String) find PGobject subclasses through Scala Native's
// reflective-instantiation registry, which this annotation enables for PGobject and all subclasses.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
class PGobject() extends Serializable with Cloneable {
  // public PGobject():
  // This is called by org.postgresql.Connection.getObject() to create the object.

  protected[util] var `type`: String | Null = null
  protected[util] var value: String | Null = null

  /**
   * This method sets the type of this object.
   *
   * <p>It should not be extended by subclasses, hence it is final</p>
   *
   * @param type a string describing the type of the object
   */
  final def setType(`type`: String): Unit = {
    this.`type` = `type`
  }

  /**
   * This method sets the value of this object. It must be overridden.
   *
   * @param value a string representation of the value of the object
   * @throws SQLException thrown if value is invalid for this type
   */
  @throws[SQLException]
  def setValue(value: String | Null): Unit = {
    this.value = value
  }

  /**
   * As this cannot change during the life of the object, it's final.
   *
   * @return the type name of this object
   */
  final def getType(): String = {
    castNonNull(`type`, "PGobject#type is uninitialized. Please call setType(String)").asInstanceOf[String]
  }

  /**
   * This must be overridden, to return the value of the object, in the form required by
   * org.postgresql.
   *
   * @return the value of this object
   */
  def getValue(): String | Null = {
    value
  }

  /**
   * Returns true if the current object wraps `null` value.
   * This might be helpful
   *
   * @return true if the current object wraps `null` value.
   */
  def isNull(): Boolean = {
    getValue() == null
  }

  /**
   * This must be overridden to allow comparisons of objects.
   *
   * @param obj Object to compare with
   * @return true if the two boxes are identical
   */
  override def equals(obj: Any): Boolean = {
    if (obj.isInstanceOf[PGobject]) {
      val otherValue: AnyRef | Null = obj.asInstanceOf[PGobject].getValue()

      if (otherValue == null) {
        return getValue() == null
      }
      return otherValue.equals(getValue())
    }
    false
  }

  /**
   * This must be overridden to allow the object to be cloned.
   */
  @throws[CloneNotSupportedException]
  override def clone(): AnyRef = {
    super.clone()
  }

  /**
   * This is defined here, so user code need not override it.
   *
   * @return the value of this object, in the syntax expected by org.postgresql
   */
  override def toString(): String = {
    getValue().asInstanceOf[String]
  }

  /**
   * Compute hash. As equals() use only value. Return the same hash for the same value.
   *
   * @return Value hashcode, 0 if value is null {@link java.util.Objects#hashCode(Object)}
   */
  override def hashCode(): Int = {
    val value = getValue()
    if (value != null) value.hashCode() else 0
  }

  // Scala: Java `protected static`. A protected member of the companion object is not visible to
  // subclasses, so it is a protected overload here, callable unqualified from subclasses as in Java.
  protected def equals(a: AnyRef | Null, b: AnyRef | Null): Boolean = {
    (a eq b) || a != null && a.equals(b)
  }
}
