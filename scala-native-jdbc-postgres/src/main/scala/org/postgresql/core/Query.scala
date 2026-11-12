/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core

import org.postgresql.core.v3.SqlSerializationContext

import java.util.{Map as JMap}

/** Abstraction of a generic Query, hiding the details of any
  * protocol-version-specific data needed to execute the query efficiently.
  */
trait Query {
  def createParameterList(): ParameterList

  def toString(parameters: ParameterList | Null): String

  def toString(
      parameters: ParameterList | Null,
      context: SqlSerializationContext
  ): String

  def getNativeSql(): String

  def getSqlCommand(): SqlCommand | Null

  def close(): Unit

  def isStatementDescribed(): Boolean

  def isEmpty(): Boolean

  def getBatchSize(): Int

  def getResultSetColumnNameIndexMap(): JMap[String, Integer] | Null

  def getSubqueries(): Array[Query] | Null
}
