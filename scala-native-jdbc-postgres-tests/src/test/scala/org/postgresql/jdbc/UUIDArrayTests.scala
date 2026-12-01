/*
 * Copyright (c) 2022, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.ServerVersion

import java.sql.Connection
import java.util.UUID

import tests.TestUtil

/** Ported from pgjdbc's org/postgresql/jdbc/UUIDArrayTest.java. */
class UUIDArrayTests extends munit.FunSuite:
  import UUIDArrayTests.*

  private var con: Connection = null

  override def beforeAll(): Unit =
    con = TestUtil.openDB()
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_6))
    val stmt = con.createStatement()
    try stmt.execute("CREATE TABLE " + TABLE_NAME + " (id int PRIMARY KEY, data1 UUID[], data2 UUID[][])")
    finally stmt.close()

  override def afterAll(): Unit =
    if con != null then
      val stmt = con.createStatement()
      try stmt.execute("DROP TABLE IF EXISTS " + TABLE_NAME)
      finally stmt.close()
      TestUtil.closeDB(con)

  test("test1DWithCreateArrayOf") {
    val c = TestUtil.openDB()
    try
      val stmt1 = c.prepareStatement(INSERT1)
      val stmt2 = c.prepareStatement(SELECT1)
      try
        stmt1.setInt(1, 100)
        stmt1.setArray(2, c.createArrayOf("uuid", uids1.asInstanceOf[Array[Object]]))
        stmt1.execute()

        stmt2.setInt(1, 100)
        stmt2.execute()
        val rs = stmt2.getResultSet()
        try
          assert(rs.next())
          val array = rs.getArray(1).getArray().asInstanceOf[Array[UUID]]
          assertEquals(array(0), uids1(0))
          assertEquals(array(1), uids1(1))
        finally rs.close()
      finally
        stmt2.close()
        stmt1.close()
    finally c.close()
  }

  test("test1DWithSetObject") {
    val c = TestUtil.openDB()
    try
      val stmt1 = c.prepareStatement(INSERT1)
      val stmt2 = c.prepareStatement(SELECT1)
      try
        stmt1.setInt(1, 101)
        stmt1.setObject(2, uids1)
        stmt1.execute()

        stmt2.setInt(1, 101)
        stmt2.execute()
        val rs = stmt2.getResultSet()
        try
          assert(rs.next())
          val array = rs.getArray(1).getArray().asInstanceOf[Array[UUID]]
          assertEquals(array(0), uids1(0))
          assertEquals(array(1), uids1(1))
        finally rs.close()
      finally
        stmt2.close()
        stmt1.close()
    finally c.close()
  }

  test("test2DWithCreateArrayOf") {
    val c = TestUtil.openDB()
    try
      val stmt1 = c.prepareStatement(INSERT2)
      val stmt2 = c.prepareStatement(SELECT2)
      try
        stmt1.setInt(1, 200)
        stmt1.setArray(2, c.createArrayOf("uuid", uids2.asInstanceOf[Array[Object]]))
        stmt1.execute()

        stmt2.setInt(1, 200)
        stmt2.execute()
        val rs = stmt2.getResultSet()
        try
          assert(rs.next())
          val array = rs.getArray(1).getArray().asInstanceOf[Array[Array[UUID]]]
          assertEquals(array(0)(0), uids2(0)(0))
          assertEquals(array(0)(1), uids2(0)(1))
        finally rs.close()
      finally
        stmt2.close()
        stmt1.close()
    finally c.close()
  }

  test("test2DWithSetObject") {
    val c = TestUtil.openDB()
    try
      val stmt1 = c.prepareStatement(INSERT2)
      val stmt2 = c.prepareStatement(SELECT2)
      try
        stmt1.setInt(1, 201)
        stmt1.setObject(2, uids2)
        stmt1.execute()

        stmt2.setInt(1, 201)
        stmt2.execute()
        val rs = stmt2.getResultSet()
        try
          assert(rs.next())
          val array = rs.getArray(1).getArray().asInstanceOf[Array[Array[UUID]]]
          assertEquals(array(0)(0), uids2(0)(0))
          assertEquals(array(0)(1), uids2(0)(1))
        finally rs.close()
      finally
        stmt2.close()
        stmt1.close()
    finally c.close()
  }

object UUIDArrayTests:
  private val TABLE_NAME = "uuid_table"
  private val INSERT1 = "INSERT INTO " + TABLE_NAME + " (id, data1) VALUES (?, ?)"
  private val INSERT2 = "INSERT INTO " + TABLE_NAME + " (id, data2) VALUES (?, ?)"
  private val SELECT1 = "SELECT data1 FROM " + TABLE_NAME + " WHERE id = ?"
  private val SELECT2 = "SELECT data2 FROM " + TABLE_NAME + " WHERE id = ?"
  private val uids1: Array[UUID] = Array(UUID.randomUUID(), UUID.randomUUID())
  private val uids2: Array[Array[UUID]] = Array(uids1)
