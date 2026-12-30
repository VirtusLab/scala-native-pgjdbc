/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection
import org.postgresql.util.{GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{ParameterMetaData, SQLException}

class PgParameterMetaData(
    private val connection: BaseConnection,
    private val oids: Array[Int]
) extends ParameterMetaData {

  @throws[SQLException]
  override def getParameterClassName(param: Int): String = {
    checkParamIndex(param)
    connection.getTypeInfo().getJavaClass(oids(param - 1))
  }

  override def getParameterCount(): Int = {
    oids.length
  }

  /** {@inheritDoc} For now report all parameters as inputs. CallableStatements may have one output,
    * but ignore that for now.
    */
  @throws[SQLException]
  override def getParameterMode(param: Int): Int = {
    checkParamIndex(param)
    ParameterMetaData.parameterModeIn
  }

  @throws[SQLException]
  override def getParameterType(param: Int): Int = {
    checkParamIndex(param)
    connection.getTypeInfo().getSQLType(oids(param - 1))
  }

  @throws[SQLException]
  override def getParameterTypeName(param: Int): String = {
    checkParamIndex(param)
    castNonNull(connection.getTypeInfo().getPGType(oids(param - 1)))
  }

  // we don't know this
  @throws[SQLException]
  override def getPrecision(param: Int): Int = {
    checkParamIndex(param)
    0
  }

  // we don't know this
  @throws[SQLException]
  override def getScale(param: Int): Int = {
    checkParamIndex(param)
    0
  }

  // we can't tell anything about nullability
  @throws[SQLException]
  override def isNullable(param: Int): Int = {
    checkParamIndex(param)
    ParameterMetaData.parameterNullableUnknown
  }

  /** {@inheritDoc} PostgreSQL doesn't have unsigned numbers
    */
  @throws[SQLException]
  override def isSigned(param: Int): Boolean = {
    checkParamIndex(param)
    connection.getTypeInfo().isSigned(oids(param - 1))
  }

  @throws[PSQLException]
  private def checkParamIndex(param: Int): Unit = {
    if (param < 1 || param > oids.length) {
      throw new PSQLException(
        GT.tr(
          "The parameter index is out of range: {0}, number of parameters: {1}.",
          Integer.valueOf(param),
          Integer.valueOf(oids.length)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean = {
    iface.isAssignableFrom(getClass())
  }

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this)
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }
}
