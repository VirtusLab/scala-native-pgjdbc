/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*
import libpq.functions.*
import libpq.types.*
import libpq.enumerations.*

class LibPQSmokeTest extends munit.FunSuite:

  def connInfo: String =
    val host = sys.env.getOrElse("PG_TEST_HOST", "localhost")
    val port = sys.env.getOrElse("PG_TEST_PORT", "5432")
    val db = sys.env.getOrElse("PG_TEST_DB", "test")
    val user = sys.env.getOrElse("PG_TEST_USER", "test")
    val password = sys.env.getOrElse("PG_TEST_PASSWORD", "test")
    s"host=$host port=$port dbname=$db user=$user password=$password"

  test("connect to postgres via libpq") {
    Zone { z ?=>
      val conn = PQconnectdb(toCString(connInfo))
      try
        val status = PQstatus(conn)
        assertEquals(
          status,
          ConnStatusType.CONNECTION_OK,
          s"Connection failed: ${fromCString(PQerrorMessage(conn))}"
        )
      finally PQfinish(conn)
    }
  }

  test("execute SELECT 1 and read result") {
    Zone { z ?=>
      val conn = PQconnectdb(toCString(connInfo))
      try
        assertEquals(PQstatus(conn), ConnStatusType.CONNECTION_OK)

        val res = PQexec(conn, c"SELECT 1 AS one")
        try
          assertEquals(PQresultStatus(res), ExecStatusType.PGRES_TUPLES_OK)
          assertEquals(PQntuples(res), 1)
          assertEquals(PQnfields(res), 1)
          val value = fromCString(PQgetvalue(res, 0, 0))
          assertEquals(value, "1")
        finally PQclear(res)
      finally PQfinish(conn)
    }
  }

  test("execute parameterized query") {
    Zone { z ?=>
      val conn = PQconnectdb(toCString(connInfo))
      try
        assertEquals(PQstatus(conn), ConnStatusType.CONNECTION_OK)

        val query = toCString("SELECT $1::int + 1 AS result")
        val paramValues = stackalloc[CString](1)
        paramValues(0) = c"42"

        val res = PQexecParams(
          conn,
          query,
          1,
          null,
          paramValues,
          null,
          null,
          0
        )
        try
          assertEquals(PQresultStatus(res), ExecStatusType.PGRES_TUPLES_OK)
          assertEquals(fromCString(PQgetvalue(res, 0, 0)), "43")
        finally PQclear(res)
      finally PQfinish(conn)
    }
  }
