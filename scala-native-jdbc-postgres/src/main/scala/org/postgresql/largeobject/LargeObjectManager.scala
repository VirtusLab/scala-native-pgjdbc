/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.largeobject

import org.postgresql.core.BaseConnection
import org.postgresql.fastpath.{Fastpath, FastpathArg}
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.sql.{ResultSet, SQLException, Statement}
import java.util.logging.Level

/** This class implements the large object interface to org.postgresql.
  *
  * It provides methods that allow client code to create, open and delete large
  * objects from the database. When opening an object, an instance of
  * org.postgresql.largeobject.LargeObject is returned, and its methods then
  * allow access to the object.
  *
  * This class can only be created by BaseConnection.
  *
  * @see
  *   org.postgresql.largeobject.LargeObject
  */
class LargeObjectManager @throws[SQLException] (conn: BaseConnection) {

  // the fastpath api for this connection
  // We need Fastpath to do anything
  private val fp: Fastpath = conn.getFastpathAPI()

  // Now get the function oid's for the api
  //
  // This is an example of Fastpath.addFunctions();
  //
  locally {
    val sql: String = {
      val base =
        if (conn.getMetaData().supportsSchemasInTableDefinitions()) {
          "SELECT p.proname,p.oid " +
            " FROM pg_catalog.pg_proc p, pg_catalog.pg_namespace n " +
            " WHERE p.pronamespace=n.oid AND n.nspname='pg_catalog' AND ("
        } else {
          "SELECT proname,oid FROM pg_proc WHERE "
        }

      val functions =
        " proname = 'lo_open'" +
          " or proname = 'lo_close'" +
          " or proname = 'lo_creat'" +
          " or proname = 'lo_unlink'" +
          " or proname = 'lo_lseek'" +
          " or proname = 'lo_lseek64'" +
          " or proname = 'lo_tell'" +
          " or proname = 'lo_tell64'" +
          " or proname = 'loread'" +
          " or proname = 'lowrite'" +
          " or proname = 'lo_truncate'" +
          " or proname = 'lo_truncate64'"

      val suffix =
        if (conn.getMetaData().supportsSchemasInTableDefinitions()) ")"
        else ""

      base + functions + suffix
    }

    val stmt: Statement = conn.createStatement()
    val res: ResultSet = stmt.executeQuery(sql)
    fp.addFunctions(res)
    res.close()
    stmt.close()

    conn.getLogger().log(Level.FINE, "Large Object initialised")
  }

  /** This opens an existing large object, based on its OID. This method assumes
    * that READ and WRITE access is required (the default).
    *
    * @param oid
    *   of large object
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by open(long)
    */
  @deprecated("As of 8.3, replaced by open(long)", "8.3")
  @throws[SQLException]
  def open(oid: Int): LargeObject = open(oid.toLong)

  /** This opens an existing large object, same as previous method, but commits
    * the transaction on close if asked.
    *
    * @param oid
    *   of large object
    * @param commitOnClose
    *   commit the transaction when this LOB will be closed
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Int, commitOnClose: Boolean): LargeObject =
    open(oid.toLong, commitOnClose)

  /** This opens an existing large object, based on its OID. This method assumes
    * that READ and WRITE access is required (the default).
    *
    * @param oid
    *   of large object
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Long): LargeObject =
    open(oid, LargeObjectManager.READWRITE, false)

  /** This opens an existing large object, same as previous method, but commits
    * the transaction on close if asked.
    *
    * @param oid
    *   of large object
    * @param commitOnClose
    *   commit the transaction when this LOB will be closed
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Long, commitOnClose: Boolean): LargeObject =
    open(oid, LargeObjectManager.READWRITE, commitOnClose)

  /** This opens an existing large object, based on its OID.
    *
    * @param oid
    *   of large object
    * @param mode
    *   mode of open
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by open(long, int)
    */
  @deprecated("As of 8.3, replaced by open(long, int)", "8.3")
  @throws[SQLException]
  def open(oid: Int, mode: Int): LargeObject =
    open(oid.toLong, mode, false)

  /** This opens an existing large object, same as previous method, but commits
    * the transaction on close if asked.
    *
    * @param oid
    *   of large object
    * @param mode
    *   mode of open
    * @param commitOnClose
    *   commit the transaction when this LOB will be closed
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Int, mode: Int, commitOnClose: Boolean): LargeObject =
    open(oid.toLong, mode, commitOnClose)

  /** This opens an existing large object, based on its OID.
    *
    * @param oid
    *   of large object
    * @param mode
    *   mode of open
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Long, mode: Int): LargeObject =
    open(oid, mode, false)

  /** This opens an existing large object, based on its OID.
    *
    * @param oid
    *   of large object
    * @param mode
    *   mode of open
    * @param commitOnClose
    *   commit the transaction when this LOB will be closed
    * @return
    *   LargeObject instance providing access to the object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def open(oid: Long, mode: Int, commitOnClose: Boolean): LargeObject = {
    if (conn.getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Large Objects may not be used in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    new LargeObject(fp, oid, mode, conn, commitOnClose)
  }

  /** This creates a large object, returning its OID.
    *
    * It defaults to READWRITE for the new object's attributes.
    *
    * @return
    *   oid of new object
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by createLO()
    */
  @deprecated("As of 8.3, replaced by createLO()", "8.3")
  @throws[SQLException]
  def create(): Int = create(LargeObjectManager.READWRITE)

  /** This creates a large object, returning its OID.
    *
    * It defaults to READWRITE for the new object's attributes.
    *
    * @return
    *   oid of new object
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def createLO(): Long = createLO(LargeObjectManager.READWRITE)

  /** This creates a large object, returning its OID.
    *
    * @param mode
    *   a bitmask describing different attributes of the new object
    * @return
    *   oid of new object
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def createLO(mode: Int): Long = {
    if (conn.getAutoCommit()) {
      throw new PSQLException(
        GT.tr("Large Objects may not be used in auto-commit mode."),
        PSQLState.NO_ACTIVE_SQL_TRANSACTION
      )
    }
    val args = new Array[FastpathArg](1)
    args(0) = new FastpathArg(mode)
    fp.getOID("lo_creat", args)
  }

  /** This creates a large object, returning its OID.
    *
    * @param mode
    *   a bitmask describing different attributes of the new object
    * @return
    *   oid of new object
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by createLO(int)
    */
  @deprecated("As of 8.3, replaced by createLO(int)", "8.3")
  @throws[SQLException]
  def create(mode: Int): Int = {
    val oid = createLO(mode)
    oid.toInt
  }

  /** This deletes a large object.
    *
    * @param oid
    *   describing object to delete
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def delete(oid: Long): Unit = {
    val args = new Array[FastpathArg](1)
    args(0) = Fastpath.createOIDArg(oid)
    fp.fastpath("lo_unlink", args)
  }

  /** This deletes a large object.
    *
    * It is identical to the delete method, and is supplied as the C API uses
    * unlink.
    *
    * @param oid
    *   describing object to delete
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by unlink(long)
    */
  @deprecated("As of 8.3, replaced by unlink(long)", "8.3")
  @throws[SQLException]
  def unlink(oid: Int): Unit = delete(oid.toLong)

  /** This deletes a large object.
    *
    * It is identical to the delete method, and is supplied as the C API uses
    * unlink.
    *
    * @param oid
    *   describing object to delete
    * @throws SQLException
    *   on error
    */
  @throws[SQLException]
  def unlink(oid: Long): Unit = delete(oid)

  /** This deletes a large object.
    *
    * @param oid
    *   describing object to delete
    * @throws SQLException
    *   on error
    * @deprecated
    *   As of 8.3, replaced by delete(long)
    */
  @deprecated("As of 8.3, replaced by delete(long)", "8.3")
  @throws[SQLException]
  def delete(oid: Int): Unit = delete(oid.toLong)
}

object LargeObjectManager {

  /** This mode indicates we want to write to an object. */
  val WRITE: Int = 0x00020000

  /** This mode indicates we want to read an object. */
  val READ: Int = 0x00040000

  /** This mode is the default. It indicates we want read and write access to a
    * large object.
    */
  val READWRITE: Int = READ | WRITE
}
