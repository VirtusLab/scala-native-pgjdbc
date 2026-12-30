/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.fastpath

import org.postgresql.core.{BaseConnection, ParameterList, QueryExecutor}
import org.postgresql.util.{ByteConverter, GT, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{ResultSet, SQLException}
import java.util.{HashMap, Map as JMap}
import java.util.logging.Level
import scala.annotation.nowarn

/** This class implements the Fastpath api.
  *
  * <p>This is a means of executing functions embedded in the backend from
  * within a java application.</p>
  *
  * <p>It is based around the file src/interfaces/libpq/fe-exec.c</p>
  *
  * Initialises the fastpath system.
  *
  * @param conn
  *   BaseConnection to attach to
  */
class Fastpath(conn: BaseConnection) {
  import Fastpath._

  // This maps the functions names to their id's (possible unique just
  // to a connection).
  private val func: JMap[String, Integer] = new HashMap[String, Integer]()
  private val executor: QueryExecutor = conn.getQueryExecutor()
  private val connection: BaseConnection = conn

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
    // Run it.
    val returnValue = fastpath(fnId, args)

    // Interpret results.
    if (!resultType || returnValue == null) {
      returnValue
    } else if (returnValue.length == 4) {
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
  @nowarn("cat=deprecation")
  def fastpath(fnId: Int, args: Array[FastpathArg]): Array[Byte] | Null = {
    // Turn fastpath array into a parameter list.
    val params: ParameterList = executor.createFastpathParameters(args.length)
    var i = 0
    while (i < args.length) {
      args(i).populateParameter(params, i + 1)
      i += 1
    }

    // Run it.
    val result: Array[Byte] | Null =
      executor.fastpathCall(fnId, params, connection.getAutoCommit())
    result
  }

  /** @param name
    *   Function name
    * @param resulttype
    *   True if the result is a numeric (Integer or Long)
    * @param args
    *   FastpathArguments to pass to fastpath
    * @return
    *   null if no data, Integer if an integer result, Long if a long result, or
    *   byte[] otherwise
    * @throws SQLException
    *   if something goes wrong
    * @see
    *   #fastpath(int, FastpathArg[])
    * @see
    *   #fastpath(String, FastpathArg[])
    * @deprecated
    *   Use [[getData]] if you expect a binary result, or one of
    *   [[getInteger]] or [[getLong]] if you expect a numeric one
    */
  @deprecated(
    "Use getData(String, FastpathArg[]) if you expect a binary result, or one of getInteger(String, FastpathArg[]) or getLong(String, FastpathArg[]) if you expect a numeric one",
    ""
  )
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
    * <p>Note: the mapping for the procedure name to function id needs to
    * exist, usually to an earlier call to addfunction().</p>
    *
    * <p>This is the preferred method to call, as function id's can/may change
    * between versions of the backend.</p>
    *
    * <p>For an example of how this works, refer to
    * org.postgresql.largeobject.LargeObject</p>
    *
    * @param name
    *   Function name
    * @param args
    *   FastpathArguments to pass to fastpath
    * @return
    *   null if no data, byte[] otherwise
    * @throws SQLException
    *   if name is unknown or if a database-access error occurs.
    * @see
    *   org.postgresql.largeobject.LargeObject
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

    if (returnValue.length == 4) {
      ByteConverter.int4(returnValue, 0)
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
    if (returnValue.length == 8) {
      ByteConverter.int8(returnValue, 0)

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
    * <p>User code should use the addFunctions method, which is based upon a
    * query, rather than hard coding the oid. The oid for a function is not
    * guaranteed to remain static, even on different servers of the same
    * version.</p>
    *
    * @param name
    *   Function name
    * @param fnid
    *   Function id
    */
  def addFunction(name: String, fnid: Int): Unit = {
    func.put(name, Int.box(fnid))
  }

  /** This takes a ResultSet containing two columns. Column 1 contains the
    * function name, Column 2 the oid.
    *
    * <p>It reads the entire ResultSet, loading the values into the function
    * table.</p>
    *
    * <p><b>REMEMBER</b> to close() the resultset after calling this!!</p>
    *
    * <p><b><em>Implementation note about function name lookups:</em></b></p>
    *
    * <p>PostgreSQL stores the function id's and their corresponding names in
    * the pg_proc table. To speed things up locally, instead of querying each
    * function from that table when required, a HashMap is used. Also, only the
    * function's required are entered into this table, keeping connection times
    * as fast as possible.</p>
    *
    * <p>The org.postgresql.largeobject.LargeObject class performs a query upon
    * it's startup, and passes the returned ResultSet to the addFunctions()
    * method here.</p>
    *
    * <p>Once this has been done, the LargeObject api refers to the functions
    * by name.</p>
    *
    * <p>Don't think that manually converting them to the oid's will work. Ok,
    * they will for now, but they can change during development (there was
    * some discussion about this for V7.0), so this is implemented to prevent
    * any unwarranted headaches in the future.</p>
    *
    * @param rs
    *   ResultSet
    * @throws SQLException
    *   if a database-access error occurs.
    * @see
    *   org.postgresql.largeobject.LargeObjectManager
    */
  @throws[SQLException]
  def addFunctions(rs: ResultSet): Unit = {
    while (rs.next()) {
      func.put(castNonNull(rs.getString(1)), Int.box(rs.getInt(2)))
    }
  }

  /** This returns the function id associated by its name.
    *
    * <p>If addFunction() or addFunctions() have not been called for this name,
    * then an SQLException is thrown.</p>
    *
    * @param name
    *   Function name to lookup
    * @return
    *   Function ID for fastpath call
    * @throws SQLException
    *   is function is unknown.
    */
  @throws[SQLException]
  def getID(name: String): Int = {
    val id: Integer | Null = func.get(name)

    // may be we could add a lookup to the database here, and store the result
    // in our lookup table, throwing the exception if that fails.
    // We must, however, ensure that if we do, any existing ResultSet is
    // unaffected, otherwise we could break user code.
    //
    // so, until we know we can do this (needs testing, on the TODO list)
    // for now, we throw the exception and do no lookups.
    if (id == null) {
      throw new PSQLException(
        GT.tr("The fastpath function {0} is unknown.", name),
        PSQLState.UNEXPECTED_ERROR
      )
    }

    id.intValue()
  }
}

object Fastpath {
  // Java passes oids around as longs, but in the backend
  // it's an unsigned int, so we use this to make the conversion
  // of long -> signed int which the backend interprets as unsigned.
  private val NUM_OIDS: Long = 4294967296L // 2^32

  /** Creates a FastpathArg with an oid parameter. This is here instead of a
    * constructor of FastpathArg because the constructor can't tell the
    * difference between an long that's really int8 and a long thats an oid.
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
