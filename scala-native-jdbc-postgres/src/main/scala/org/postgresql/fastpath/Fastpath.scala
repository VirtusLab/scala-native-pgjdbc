/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.fastpath

import org.postgresql.core.BaseConnection
import org.postgresql.util.{ByteConverter, GT, PSQLException, PSQLState}

import java.sql.{ResultSet, SQLException}
import java.util.logging.Level
import scala.collection.mutable

/** This class implements the Fastpath api.
  *
  * It is a means of executing functions embedded in the backend from within a
  * java application.
  *
  * It is based around the file src/interfaces/libpq/fe-exec.c
  */
class Fastpath(conn: BaseConnection) {
  import Fastpath._

  private val func: mutable.Map[String, Int] = mutable.HashMap.empty
  private val executor = conn.getQueryExecutor()
  private val connection = conn

  /** Send a function call to the PostgreSQL backend.
    *
    * @param fnId
    *   Function id
    * @param resultType
    *   True if the result is a numeric (Integer or Long)
    * @param args
    *   FastpathArguments to pass to fastpath
    * @return
    *   null if no data, Integer if an integer result, Long if a long result, or
    *   byte[] otherwise
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @deprecated("please use fastpath(int, FastpathArg[])", "")
  @throws[SQLException]
  def fastpath(
      fnId: Int,
      resultType: Boolean,
      args: Array[FastpathArg]
  ): AnyRef | Null = {
    val returnValue = fastpath(fnId, args)

    if (!resultType || returnValue == null) {
      return returnValue
    }

    if (returnValue.length == 4) {
      Int.box(ByteConverter.int4(returnValue, 0))
    } else if (returnValue.length == 8) {
      Long.box(ByteConverter.int8(returnValue, 0))
    } else {
      throw new PSQLException(
        GT.tr(
          "Fastpath call {0} - No result was returned and we expected a numeric.",
          Int.box(fnId)
        ),
        PSQLState.NO_DATA
      )
    }
  }

  /** Send a function call to the PostgreSQL backend.
    *
    * @param fnId
    *   Function id
    * @param args
    *   FastpathArguments to pass to fastpath
    * @return
    *   null if no data, byte[] otherwise
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def fastpath(fnId: Int, args: Array[FastpathArg]): Array[Byte] | Null = {
    val params = executor.createFastpathParameters(args.length)
    var i = 0
    while (i < args.length) {
      args(i).populateParameter(params, i + 1)
      i += 1
    }
    executor.fastpathCall(fnId, params, connection.getAutoCommit())
  }

  /** Send a function call to the PostgreSQL backend by name.
    */
  @deprecated("Use getData/getInteger/getLong instead", "")
  @throws[SQLException]
  def fastpath(
      name: String,
      resulttype: Boolean,
      args: Array[FastpathArg]
  ): AnyRef | Null = {
    connection.getLogger().log(Level.FINEST, "Fastpath: calling {0}", name)
    fastpath(getID(name), resulttype, args)
  }

  /** Send a function call to the PostgreSQL backend by name.
    *
    * @param name
    *   Function name
    * @param args
    *   FastpathArguments to pass to fastpath
    * @return
    *   null if no data, byte[] otherwise
    * @throws SQLException
    *   if name is unknown or if a database-access error occurs.
    */
  @throws[SQLException]
  def fastpath(name: String, args: Array[FastpathArg]): Array[Byte] | Null = {
    connection.getLogger().log(Level.FINEST, "Fastpath: calling {0}", name)
    fastpath(getID(name), args)
  }

  /** This convenience method assumes that the return value is an integer.
    *
    * @param name
    *   Function name
    * @param args
    *   Function arguments
    * @return
    *   integer result
    * @throws SQLException
    *   if a database-access error occurs or no result
    */
  @throws[SQLException]
  def getInteger(name: String, args: Array[FastpathArg]): Int = {
    val returnValue = fastpath(name, args)
    if (returnValue == null) {
      throw new PSQLException(
        GT.tr(
          "Fastpath call {0} - No result was returned and we expected an integer.",
          name
        ),
        PSQLState.NO_DATA
      )
    }

    if (returnValue.nn.length == 4) {
      ByteConverter.int4(returnValue.nn, 0)
    } else {
      throw new PSQLException(
        GT.tr(
          "Fastpath call {0} - No result was returned or wrong size while expecting an integer.",
          name
        ),
        PSQLState.NO_DATA
      )
    }
  }

  /** This convenience method assumes that the return value is a long (bigint).
    *
    * @param name
    *   Function name
    * @param args
    *   Function arguments
    * @return
    *   long result
    * @throws SQLException
    *   if a database-access error occurs or no result
    */
  @throws[SQLException]
  def getLong(name: String, args: Array[FastpathArg]): Long = {
    val returnValue = fastpath(name, args)
    if (returnValue == null) {
      throw new PSQLException(
        GT.tr(
          "Fastpath call {0} - No result was returned and we expected a long.",
          name
        ),
        PSQLState.NO_DATA
      )
    }
    if (returnValue.nn.length == 8) {
      ByteConverter.int8(returnValue.nn, 0)
    } else {
      throw new PSQLException(
        GT.tr(
          "Fastpath call {0} - No result was returned or wrong size while expecting a long.",
          name
        ),
        PSQLState.NO_DATA
      )
    }
  }

  /** This convenience method assumes that the return value is an oid.
    *
    * @param name
    *   Function name
    * @param args
    *   Function arguments
    * @return
    *   oid of the given call
    * @throws SQLException
    *   if a database-access error occurs or no result
    */
  @throws[SQLException]
  def getOID(name: String, args: Array[FastpathArg]): Long = {
    var oid: Long = getInteger(name, args)
    if (oid < 0) {
      oid += NUM_OIDS
    }
    oid
  }

  /** This convenience method assumes that the return value is not an Integer.
    *
    * @param name
    *   Function name
    * @param args
    *   Function arguments
    * @return
    *   byte[] array containing result
    * @throws SQLException
    *   if a database-access error occurs or no result
    */
  @throws[SQLException]
  def getData(name: String, args: Array[FastpathArg]): Array[Byte] | Null =
    fastpath(name, args)

  /** This adds a function to our lookup table.
    *
    * @param name
    *   Function name
    * @param fnid
    *   Function id
    */
  def addFunction(name: String, fnid: Int): Unit =
    func.put(name, fnid)

  /** This takes a ResultSet containing two columns. Column 1 contains the
    * function name, Column 2 the oid.
    *
    * @param rs
    *   ResultSet
    * @throws SQLException
    *   if a database-access error occurs.
    */
  @throws[SQLException]
  def addFunctions(rs: ResultSet): Unit = {
    while (rs.next()) {
      func.put(rs.getString(1).nn, rs.getInt(2))
    }
  }

  /** This returns the function id associated by its name.
    *
    * @param name
    *   Function name to lookup
    * @return
    *   Function ID for fastpath call
    * @throws SQLException
    *   if function is unknown.
    */
  @throws[SQLException]
  def getID(name: String): Int = {
    func.get(name) match {
      case Some(id) => id
      case None     =>
        throw new PSQLException(
          GT.tr("The fastpath function {0} is unknown.", name),
          PSQLState.UNEXPECTED_ERROR
        )
    }
  }
}

object Fastpath {
  // Java passes oids around as longs, but in the backend
  // it's an unsigned int, so we use this to make the conversion
  private val NUM_OIDS: Long = 4294967296L // 2^32

  /** Creates a FastpathArg with an oid parameter.
    *
    * @param oid
    *   input oid
    * @return
    *   FastpathArg with an oid parameter
    */
  def createOIDArg(oid: Long): FastpathArg = {
    var o = oid
    if (o > Integer.MAX_VALUE) {
      o -= NUM_OIDS
    }
    new FastpathArg(o.toInt)
  }
}
