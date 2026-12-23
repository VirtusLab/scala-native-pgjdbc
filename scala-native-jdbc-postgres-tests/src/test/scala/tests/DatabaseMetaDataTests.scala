/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, DatabaseMetaData, PreparedStatement, ResultSet, ResultSetMetaData, SQLException, Statement, Types}
import java.util.{ArrayList, Arrays, Collections, HashSet, Properties}
import scala.jdk.CollectionConverters.*

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion

class DatabaseMetaDataTests extends munit.FunSuite:

  // Ported from pgjdbc's DatabaseMetaDataTest.java

  case class ConnFixture(con: Connection)

  val connFixture: FunFixture[ConnFixture] = FunFixture[ConnFixture](
    setup = { _ =>
      val con = TestUtil.openDB()
      setUp(con)
      ConnFixture(con)
    },
    teardown = { f =>
      tearDown(f.con)
      TestUtil.closeDB(f.con)
    }
  )

  val binaryConnFixture: FunFixture[ConnFixture] = FunFixture[ConnFixture](
    setup = { _ =>
      val props = new Properties()
      PGProperty.PREPARE_THRESHOLD.set(props, -1)
      val con = TestUtil.openDB(props)
      setUp(con)
      ConnFixture(con)
    },
    teardown = { f =>
      tearDown(f.con)
      TestUtil.closeDB(f.con)
    }
  )

  private def setUp(con: Connection): Unit =
    TestUtil.createTable(con, "bestrowid", "id int4 primary key")
    TestUtil.createTable(con, "metadatatest",
      "id int4, name text, updated timestamptz, colour text, quest text")
    TestUtil.createTable(con, "precision_test", "implicit_precision numeric")
    TestUtil.dropSequence(con, "sercoltest_b_seq")
    TestUtil.dropSequence(con, "sercoltest_c_seq")
    TestUtil.createTable(con, "sercoltest", "a int, b serial, c bigserial")
    TestUtil.createTable(con, "\"a\\\"", "a int4")
    TestUtil.createTable(con, "\"a'\"", "a int4")
    TestUtil.createTable(con, "arraytable", "a numeric(5,2)[], b varchar(100)[]")
    TestUtil.createTable(con, "intarraytable", "a int4[], b int4[][]")
    TestUtil.createView(con, "viewtest", "SELECT id, quest FROM metadatatest")
    TestUtil.dropType(con, "custom")
    TestUtil.dropType(con, "_custom")
    TestUtil.createCompositeType(con, "custom", "i int", false)
    TestUtil.createCompositeType(con, "_custom", "f float", false)

    TestUtil.createTable(con, "duplicate", "x text")
    TestUtil.execute(con, "comment on table duplicate is 'duplicate table'")
    TestUtil.execute(con, "create or replace function bar() returns integer language sql as $$ select 1 $$")
    TestUtil.execute(con, "comment on function bar() is 'bar function'")
    val conPriv = TestUtil.openPrivilegedDB()
    try
      TestUtil.execute(conPriv, "update pg_description set objoid = 'duplicate'::regclass where objoid = 'bar'::regproc")
    finally
      conPriv.close()

    val hasV83 = TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3)
    TestUtil.createTable(con, "customtable",
      "c1 custom, c2 _custom" + (if hasV83 then ", c3 custom[], c4 _custom[]" else ""))

    val stmt = con.createStatement()
    stmt.execute("comment on table metadatatest is 'this is a table comment'")
    stmt.execute("comment on column metadatatest.id is 'this is a column comment'")

    stmt.execute("CREATE OR REPLACE FUNCTION f1(int, varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
    stmt.execute("CREATE OR REPLACE FUNCTION f2(a int, b varchar) RETURNS int AS 'SELECT 1;' LANGUAGE SQL")
    stmt.execute("CREATE OR REPLACE FUNCTION f3(IN a int, INOUT b varchar, OUT c timestamptz) AS $f$ BEGIN b := 'a'; c := now(); return; END; $f$ LANGUAGE plpgsql")
    stmt.execute("CREATE OR REPLACE FUNCTION f4(int) RETURNS metadatatest AS 'SELECT 1, ''a''::text, now(), ''c''::text, ''q''::text' LANGUAGE SQL")
    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4) then
      stmt.execute("CREATE OR REPLACE FUNCTION f5() RETURNS TABLE (i int) LANGUAGE sql AS 'SELECT 1'")

    stmt.execute("CREATE OR REPLACE FUNCTION f6(numeric, integer) returns integer as 'BEGIN return $1::integer & $2;END;' language plpgsql immutable;")
    stmt.execute("DROP OPERATOR IF EXISTS & (numeric, integer)")
    stmt.execute("CREATE OPERATOR & (LEFTARG = numeric, RIGHTARG = integer, PROCEDURE = f6)")

    TestUtil.createDomain(con, "nndom", "int not null")
    TestUtil.createDomain(con, "varbit2", "varbit(3)")
    TestUtil.createDomain(con, "float83", "numeric(8,3)")

    TestUtil.createTable(con, "domaintable", "id nndom, v varbit2, f float83")
    stmt.close()

    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
      val tableName = "pk_include_column"
      val indexName = tableName + "_pkey"
      TestUtil.createTable(con, tableName, "a INT, b INT, c INT, d INT")
      TestUtil.execute(con, s"CREATE UNIQUE INDEX IF NOT EXISTS $indexName ON $tableName (b,d) INCLUDE (a)")
      TestUtil.execute(con, s"ALTER TABLE $tableName ADD PRIMARY KEY USING INDEX $indexName")

    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v12) then
      TestUtil.createTable(con, "employee",
        "id int GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, hours_per_week decimal(3,2), rate_per_hour decimal(3,2), gross_pay decimal GENERATED ALWAYS AS (hours_per_week * rate_per_hour) STORED")

  private def tearDown(con: Connection): Unit =
    val stmt = con.createStatement()
    stmt.execute("DROP FUNCTION f4(int)")
    TestUtil.execute(con, "drop function bar()")
    TestUtil.dropTable(con, "duplicate")
    TestUtil.dropTable(con, "bestrowid")
    TestUtil.dropView(con, "viewtest")
    TestUtil.dropTable(con, "metadatatest")
    TestUtil.dropTable(con, "sercoltest")
    TestUtil.dropSequence(con, "sercoltest_b_seq")
    TestUtil.dropSequence(con, "sercoltest_c_seq")
    TestUtil.dropTable(con, "precision_test")
    TestUtil.dropTable(con, "\"a\\\"")
    TestUtil.dropTable(con, "\"a'\"")
    TestUtil.dropTable(con, "arraytable")
    TestUtil.dropTable(con, "intarraytable")
    TestUtil.dropTable(con, "customtable")
    TestUtil.dropType(con, "custom")
    TestUtil.dropType(con, "_custom")

    stmt.execute("DROP FUNCTION f1(int, varchar)")
    stmt.execute("DROP FUNCTION f2(int, varchar)")
    stmt.execute("DROP FUNCTION f3(int, varchar)")
    stmt.execute("DROP OPERATOR IF EXISTS & (numeric, integer)")
    stmt.execute("DROP FUNCTION f6(numeric, integer)")
    TestUtil.dropTable(con, "domaintable")
    TestUtil.dropDomain(con, "nndom")
    TestUtil.dropDomain(con, "varbit2")
    TestUtil.dropDomain(con, "float83")

    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
      TestUtil.dropTable(con, "pk_include_column")

    if TestUtil.haveMinimumServerVersion(con, ServerVersion.v12) then
      TestUtil.dropTable(con, "employee")

    stmt.close()

  for mode <- List(BinaryMode.Regular, BinaryMode.Force) do
    val fixture = if mode == BinaryMode.Regular then connFixture else binaryConnFixture
    val suffix = s" ($mode)"

    fixture.test(("arrayTypeInfo" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      var rs = dbmd.getColumns(null, null, "intarraytable", "a")
      assert(rs.next())
      assertEquals("_int4", rs.getString("TYPE_NAME"))
      con.createArrayOf("integer", Array[Integer]().asInstanceOf[Array[Object]])
      TestUtil.closeQuietly(rs)
      rs = dbmd.getColumns(null, null, "intarraytable", "a")
      assert(rs.next())
      assertEquals("_int4", rs.getString("TYPE_NAME"))
      TestUtil.closeQuietly(rs)
    }

    fixture.test(("arrayInt4DoubleDim" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      var rs = dbmd.getColumns(null, null, "intarraytable", "b")
      assert(rs.next())
      assertEquals("_int4", rs.getString("TYPE_NAME"))
      con.createArrayOf("int4", Array(Array(1, 2), Array(3, 4)))
      rs = dbmd.getColumns(null, null, "intarraytable", "b")
      assert(rs.next())
      assertEquals("_int4", rs.getString("TYPE_NAME"))
    }

    fixture.test(("customArrayTypeInfo" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      var res = dbmd.getColumns(null, null, "customtable", null)
      assert(res.next())
      assertEquals("custom", res.getString("TYPE_NAME"))
      assert(res.next())
      assertEquals("_custom", res.getString("TYPE_NAME"))
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3) then
        assert(res.next())
        assertEquals("__custom", res.getString("TYPE_NAME"))
        assert(res.next())
        if TestUtil.haveMinimumServerVersion(con, ServerVersion.v16) then
          assertEquals("__custom_1", res.getString("TYPE_NAME"))
        else
          assertEquals("___custom", res.getString("TYPE_NAME"))
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3) then
        con.createArrayOf("custom", Array[Object]())
        res = dbmd.getColumns(null, null, "customtable", null)
        assert(res.next())
        assertEquals("custom", res.getString("TYPE_NAME"))
        assert(res.next())
        assertEquals("_custom", res.getString("TYPE_NAME"))
        assert(res.next())
        assertEquals("__custom", res.getString("TYPE_NAME"))
        assert(res.next())
        if TestUtil.haveMinimumServerVersion(con, ServerVersion.v16) then
          assertEquals("__custom_1", res.getString("TYPE_NAME"))
        else
          assertEquals("___custom", res.getString("TYPE_NAME"))
    }

    fixture.test(("tables_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      var rs = dbmd.getTables("", "", "metadatates%", Array("TABLE"))
      assert(!rs.next())
      rs.close()

      rs = dbmd.getColumns("", "", "meta%", "%")
      assert(!rs.next())
      rs.close()
    }

    fixture.test(("tables_whenWrongCatalogGetMetaData_expectNoException" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getTables("FakeCatalog", "", null, Array("TABLE"))
      assert(!rs.next())

      val resultSetMetaData = rs.getMetaData()
      for col <- 1 to resultSetMetaData.getColumnCount() do
        resultSetMetaData.getColumnLabel(col)

      rs.close()
    }

    fixture.test(("tables" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getTables(null, null, "metadatates%", Array("TABLE"))
      assert(rs.next())
      val tableName = rs.getString("TABLE_NAME")
      assertEquals("metadatatest", tableName)
      val tableType = rs.getString("TABLE_TYPE")
      assertEquals("TABLE", tableType)
      assertEquals(5, rs.findColumn("REMARKS"))
      assertEquals(6, rs.findColumn("TYPE_CAT"))
      assertEquals(7, rs.findColumn("TYPE_SCHEM"))
      assertEquals(8, rs.findColumn("TYPE_NAME"))
      assertEquals(9, rs.findColumn("SELF_REFERENCING_COL_NAME"))
      assertEquals(10, rs.findColumn("REF_GENERATION"))

      assert(!rs.next(), "getTables() returned too many rows")
      rs.close()

      val rs2 = dbmd.getColumns(null, null, "meta%", "%")
      assert(rs2.next())
      assertEquals("metadatatest", rs2.getString("TABLE_NAME"))
      assertEquals("id", rs2.getString("COLUMN_NAME"))
      assertEquals(Types.INTEGER, rs2.getInt("DATA_TYPE"))

      assert(rs2.next())
      assertEquals("metadatatest", rs2.getString("TABLE_NAME"))
      assertEquals("name", rs2.getString("COLUMN_NAME"))
      assertEquals(Types.VARCHAR, rs2.getInt("DATA_TYPE"))

      assert(rs2.next())
      assertEquals("metadatatest", rs2.getString("TABLE_NAME"))
      assertEquals("updated", rs2.getString("COLUMN_NAME"))
      assertEquals(Types.TIMESTAMP, rs2.getInt("DATA_TYPE"))
    }

    fixture.test(("crossReference_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "ww")
        TestUtil.dropTable(con1, "vv")
        TestUtil.createTable(con1, "vv", "a int not null, b int not null, constraint vv_pkey primary key ( a, b )")
        TestUtil.createTable(con1, "ww",
          "m int not null, n int not null, constraint m_pkey primary key ( m, n ), constraint ww_m_fkey foreign key ( m, n ) references vv ( a, b )")

        val dbmd = con.getMetaData()
        assert(dbmd != null)

        val rs = dbmd.getCrossReference("", "", "vv", null, null, "ww")
        assert(!rs.next())

        TestUtil.dropTable(con1, "ww")
        TestUtil.dropTable(con1, "vv")
      finally
        con1.close()
    }

    fixture.test(("crossReference" + suffix)) { f =>
      val con = f.con
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "ww")
        TestUtil.dropTable(con1, "vv")
        TestUtil.createTable(con1, "vv", "a int not null, b int not null, constraint vv_pkey primary key ( a, b )")
        TestUtil.createTable(con1, "ww",
          "m int not null, n int not null, constraint m_pkey primary key ( m, n ), constraint ww_m_fkey foreign key ( m, n ) references vv ( a, b )")

        val dbmd = con.getMetaData()
        assert(dbmd != null)

        val rs = dbmd.getCrossReference(null, null, "vv", null, null, "ww")
        val expectedPkColumnNames = Array("a", "b")
        val expectedFkColumnNames = Array("m", "n")
        var numRows = 0
        var j = 1

        while rs.next() do
          val pkTableName = rs.getString("PKTABLE_NAME")
          assertEquals("vv", pkTableName)

          val pkColumnName = rs.getString("PKCOLUMN_NAME")
          assertEquals(expectedPkColumnNames(j - 1), pkColumnName)

          val fkTableName = rs.getString("FKTABLE_NAME")
          assertEquals("ww", fkTableName)

          val fkColumnName = rs.getString("FKCOLUMN_NAME")
          assertEquals(expectedFkColumnNames(j - 1), fkColumnName)

          val fkName = rs.getString("FK_NAME")
          assertEquals("ww_m_fkey", fkName)

          val pkName = rs.getString("PK_NAME")
          assertEquals("vv_pkey", pkName)

          val keySeq = rs.getInt("KEY_SEQ")
          assertEquals(j, keySeq)
          numRows += 1
          j += 1

        assertEquals(2, numRows)

        TestUtil.dropTable(con1, "ww")
        TestUtil.dropTable(con1, "vv")
      finally
        con1.close()
    }

    fixture.test(("foreignKeyActions_whenSchemaArgEmpty_expectNoResults" + suffix)) { f =>
      val conn = TestUtil.openDB()
      try
        TestUtil.dropTable(conn, "fkt2")
        TestUtil.dropTable(conn, "fkt1")
        TestUtil.dropTable(conn, "pkt")
        TestUtil.createTable(conn, "pkt", "id int primary key")
        TestUtil.createTable(conn, "fkt1",
          "id int references pkt on update restrict on delete cascade")
        TestUtil.createTable(conn, "fkt2",
          "id int references pkt on update set null on delete set default")
        val dbmd = conn.getMetaData()

        var rs = dbmd.getImportedKeys(null, "", "fkt1")
        assert(!rs.next())
        rs.close()

        rs = dbmd.getImportedKeys(null, "", "fkt2")
        assert(!rs.next())
        rs.close()

        TestUtil.dropTable(conn, "fkt2")
        TestUtil.dropTable(conn, "fkt1")
        TestUtil.dropTable(conn, "pkt")
      finally
        conn.close()
    }

    fixture.test(("foreignKeyActions" + suffix)) { f =>
      val conn = TestUtil.openDB()
      try
        TestUtil.dropTable(conn, "fkt2")
        TestUtil.dropTable(conn, "fkt1")
        TestUtil.dropTable(conn, "pkt")
        TestUtil.createTable(conn, "pkt", "id int primary key")
        TestUtil.createTable(conn, "fkt1",
          "id int references pkt on update restrict on delete cascade")
        TestUtil.createTable(conn, "fkt2",
          "id int references pkt on update set null on delete set default")
        val dbmd = conn.getMetaData()

        var rs = dbmd.getImportedKeys(null, null, "fkt1")
        assert(rs.next())
        assertEquals(DatabaseMetaData.importedKeyRestrict, rs.getInt("UPDATE_RULE"))
        assertEquals(DatabaseMetaData.importedKeyCascade, rs.getInt("DELETE_RULE"))
        rs.close()

        rs = dbmd.getImportedKeys(null, null, "fkt2")
        assert(rs.next())
        assertEquals(DatabaseMetaData.importedKeySetNull, rs.getInt("UPDATE_RULE"))
        assertEquals(DatabaseMetaData.importedKeySetDefault, rs.getInt("DELETE_RULE"))
        rs.close()

        TestUtil.dropTable(conn, "fkt2")
        TestUtil.dropTable(conn, "fkt1")
        TestUtil.dropTable(conn, "pkt")
      finally
        conn.close()
    }

    fixture.test(("foreignKeysToUniqueIndexes_whenCatalogAndSchemaArgsEmpty" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
        TestUtil.createTable(con1, "pkt",
          "a int not null, b int not null, CONSTRAINT pkt_pk_a PRIMARY KEY (a), CONSTRAINT pkt_un_b UNIQUE (b)")
        TestUtil.createTable(con1, "fkt",
          "c int, d int, CONSTRAINT fkt_fk_c FOREIGN KEY (c) REFERENCES pkt(b)")

        val dbmd = f.con.getMetaData()
        val rs = dbmd.getImportedKeys("", "", "fkt")
        assert(!rs.next())

        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
      finally
        con1.close()
    }

    fixture.test(("foreignKeysToUniqueIndexes" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
        TestUtil.createTable(con1, "pkt",
          "a int not null, b int not null, CONSTRAINT pkt_pk_a PRIMARY KEY (a), CONSTRAINT pkt_un_b UNIQUE (b)")
        TestUtil.createTable(con1, "fkt",
          "c int, d int, CONSTRAINT fkt_fk_c FOREIGN KEY (c) REFERENCES pkt(b)")

        val dbmd = f.con.getMetaData()
        val rs = dbmd.getImportedKeys(null, null, "fkt")
        var j = 0
        while rs.next() do
          assertEquals("pkt", rs.getString("PKTABLE_NAME"))
          assertEquals("fkt", rs.getString("FKTABLE_NAME"))
          assertEquals("pkt_un_b", rs.getString("PK_NAME"))
          assertEquals("b", rs.getString("PKCOLUMN_NAME"))
          j += 1
        assertEquals(1, j)

        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
      finally
        con1.close()
    }

    fixture.test(("multiColumnForeignKeys_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
        TestUtil.createTable(con1, "pkt",
          "a int not null, b int not null, CONSTRAINT pkt_pk PRIMARY KEY (a,b)")
        TestUtil.createTable(con1, "fkt",
          "c int, d int, CONSTRAINT fkt_fk_pkt FOREIGN KEY (c,d) REFERENCES pkt(b,a)")

        val dbmd = f.con.getMetaData()
        val rs = dbmd.getImportedKeys("", "", "fkt")
        assert(!rs.next())

        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
      finally
        con1.close()
    }

    fixture.test(("multiColumnForeignKeys" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
        TestUtil.createTable(con1, "pkt",
          "a int not null, b int not null, CONSTRAINT pkt_pk PRIMARY KEY (a,b)")
        TestUtil.createTable(con1, "fkt",
          "c int, d int, CONSTRAINT fkt_fk_pkt FOREIGN KEY (c,d) REFERENCES pkt(b,a)")

        val dbmd = f.con.getMetaData()
        val rs = dbmd.getImportedKeys(null, null, "fkt")
        var j = 0
        while rs.next() do
          assertEquals("pkt", rs.getString("PKTABLE_NAME"))
          assertEquals("fkt", rs.getString("FKTABLE_NAME"))
          assertEquals(j + 1, rs.getInt("KEY_SEQ"))
          if j == 0 then
            assertEquals("b", rs.getString("PKCOLUMN_NAME"))
            assertEquals("c", rs.getString("FKCOLUMN_NAME"))
          else
            assertEquals("a", rs.getString("PKCOLUMN_NAME"))
            assertEquals("d", rs.getString("FKCOLUMN_NAME"))
          j += 1
        assertEquals(2, j)

        TestUtil.dropTable(con1, "fkt")
        TestUtil.dropTable(con1, "pkt")
      finally
        con1.close()
    }

    fixture.test(("sameTableForeignKeys_whenSchemaArgEmpty_expectNoResults" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "person")
        TestUtil.createTable(con1, "person",
          "FIRST_NAME character varying(100) NOT NULL," +
          "LAST_NAME character varying(100) NOT NULL," +
          "FIRST_NAME_PARENT_1 character varying(100)," +
          "LAST_NAME_PARENT_1 character varying(100)," +
          "FIRST_NAME_PARENT_2 character varying(100)," +
          "LAST_NAME_PARENT_2 character varying(100)," +
          "CONSTRAINT PERSON_pkey PRIMARY KEY (FIRST_NAME , LAST_NAME )," +
          "CONSTRAINT PARENT_1_fkey FOREIGN KEY (FIRST_NAME_PARENT_1, LAST_NAME_PARENT_1)" +
          "REFERENCES PERSON (FIRST_NAME, LAST_NAME) MATCH SIMPLE " +
          "ON UPDATE CASCADE ON DELETE CASCADE," +
          "CONSTRAINT PARENT_2_fkey FOREIGN KEY (FIRST_NAME_PARENT_2, LAST_NAME_PARENT_2)" +
          "REFERENCES PERSON (FIRST_NAME, LAST_NAME) MATCH SIMPLE " +
          "ON UPDATE CASCADE ON DELETE CASCADE")

        val dbmd = f.con.getMetaData()
        assert(dbmd != null)
        val rs = dbmd.getImportedKeys(null, "", "person")
        assert(!rs.next())

        TestUtil.dropTable(con1, "person")
      finally
        con1.close()
    }

    fixture.test(("sameTableForeignKeys" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "person")
        TestUtil.createTable(con1, "person",
          "FIRST_NAME character varying(100) NOT NULL," +
          "LAST_NAME character varying(100) NOT NULL," +
          "FIRST_NAME_PARENT_1 character varying(100)," +
          "LAST_NAME_PARENT_1 character varying(100)," +
          "FIRST_NAME_PARENT_2 character varying(100)," +
          "LAST_NAME_PARENT_2 character varying(100)," +
          "CONSTRAINT PERSON_pkey PRIMARY KEY (FIRST_NAME , LAST_NAME )," +
          "CONSTRAINT PARENT_1_fkey FOREIGN KEY (FIRST_NAME_PARENT_1, LAST_NAME_PARENT_1)" +
          "REFERENCES PERSON (FIRST_NAME, LAST_NAME) MATCH SIMPLE " +
          "ON UPDATE CASCADE ON DELETE CASCADE," +
          "CONSTRAINT PARENT_2_fkey FOREIGN KEY (FIRST_NAME_PARENT_2, LAST_NAME_PARENT_2)" +
          "REFERENCES PERSON (FIRST_NAME, LAST_NAME) MATCH SIMPLE " +
          "ON UPDATE CASCADE ON DELETE CASCADE")

        val dbmd = f.con.getMetaData()
        assert(dbmd != null)
        val rs = dbmd.getImportedKeys(null, null, "person")

        val fkNames = new ArrayList[String]()

        var lastFieldCount = -1
        while rs.next() do
          val pkTableName = rs.getString("PKTABLE_NAME")
          assertEquals("person", pkTableName)

          val pkColumnName = rs.getString("PKCOLUMN_NAME")
          assert("first_name" == pkColumnName || "last_name" == pkColumnName)

          val fkTableName = rs.getString("FKTABLE_NAME")
          assertEquals("person", fkTableName)

          val fkName = rs.getString("FK_NAME")
          val seq = rs.getInt("KEY_SEQ")
          if seq == 1 then
            assert(!fkNames.contains(fkName))
            fkNames.add(fkName)
            assert(lastFieldCount < 0 || lastFieldCount == 2)
          else
            assertEquals(fkNames.get(fkNames.size() - 1), fkName)
            assertEquals(seq, lastFieldCount + 1)
          lastFieldCount = seq

        assertEquals(2, fkNames.size())

        TestUtil.dropTable(con1, "person")
      finally
        con1.close()
    }

    fixture.test(("foreignKeys_whenSchemaArgNull_expectNoResults" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "users")
        TestUtil.dropTable(con1, "people")
        TestUtil.dropTable(con1, "policy")
        TestUtil.createTable(con1, "people", "id int4 primary key, name text")
        TestUtil.createTable(con1, "policy", "id int4 primary key, name text")
        TestUtil.createTable(con1, "users",
          "id int4 primary key, people_id int4, policy_id int4," +
          "CONSTRAINT people FOREIGN KEY (people_id) references people(id)," +
          "constraint policy FOREIGN KEY (policy_id) references policy(id)")

        val dbmd = f.con.getMetaData()
        assert(dbmd != null)

        var rs = dbmd.getImportedKeys(null, "", "users")
        assert(!rs.next())
        rs.close()

        rs = dbmd.getExportedKeys(null, "", "people")
        assert(!rs.next())
        rs.close()

        TestUtil.dropTable(con1, "users")
        TestUtil.dropTable(con1, "people")
        TestUtil.dropTable(con1, "policy")
      finally
        con1.close()
    }

    fixture.test(("foreignKeys" + suffix)) { f =>
      val con1 = TestUtil.openDB()
      try
        TestUtil.dropTable(con1, "users")
        TestUtil.dropTable(con1, "people")
        TestUtil.dropTable(con1, "policy")
        TestUtil.createTable(con1, "people", "id int4 primary key, name text")
        TestUtil.createTable(con1, "policy", "id int4 primary key, name text")
        TestUtil.createTable(con1, "users",
          "id int4 primary key, people_id int4, policy_id int4," +
          "CONSTRAINT people FOREIGN KEY (people_id) references people(id)," +
          "constraint policy FOREIGN KEY (policy_id) references policy(id)")

        val dbmd = f.con.getMetaData()
        assert(dbmd != null)

        var rs = dbmd.getImportedKeys(null, null, "users")
        var j = 0
        while rs.next() do
          val pkTableName = rs.getString("PKTABLE_NAME")
          assert("people" == pkTableName || "policy" == pkTableName)

          val pkColumnName = rs.getString("PKCOLUMN_NAME")
          assertEquals("id", pkColumnName)

          val fkTableName = rs.getString("FKTABLE_NAME")
          assertEquals("users", fkTableName)

          val fkColumnName = rs.getString("FKCOLUMN_NAME")
          assert("people_id" == fkColumnName || "policy_id" == fkColumnName)

          val fkName = rs.getString("FK_NAME")
          assert(fkName.startsWith("people") || fkName.startsWith("policy"))

          val pkName = rs.getString("PK_NAME")
          assert("people_pkey" == pkName || "policy_pkey" == pkName)

          j += 1

        assertEquals(2, j)

        rs = dbmd.getExportedKeys(null, null, "people")

        assert(rs.next())

        assertEquals("people", rs.getString("PKTABLE_NAME"))
        assertEquals("id", rs.getString("PKCOLUMN_NAME"))

        assertEquals("users", rs.getString("FKTABLE_NAME"))
        assertEquals("people_id", rs.getString("FKCOLUMN_NAME"))

        assert(rs.getString("FK_NAME").startsWith("people"))

        TestUtil.dropTable(con1, "users")
        TestUtil.dropTable(con1, "people")
        TestUtil.dropTable(con1, "policy")
      finally
        con1.close()
    }

    fixture.test(("numericPrecision" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getColumns(null, "public", "precision_test", "%")
      assert(rs.next(), "It should have a row for the first column")
      assertEquals(0, rs.getInt("COLUMN_SIZE"), "The column size should be zero")
      assert(!rs.next(), "It should have a single column")
    }

    fixture.test(("columns" + suffix)) { f =>
      val con = f.con
      val metadataColumns = Array("TABLE_CAT", "TABLE_SCHEM", "TABLE_NAME", "COLUMN_NAME",
        "DATA_TYPE", "TYPE_NAME", "COLUMN_SIZE", "BUFFER_LENGTH",
        "DECIMAL_DIGITS", "NUM_PREC_RADIX", "NULLABLE", "REMARKS",
        "COLUMN_DEF", "SQL_DATA_TYPE", "SQL_DATETIME_SUB", "CHAR_OCTET_LENGTH",
        "ORDINAL_POSITION", "IS_NULLABLE", "SCOPE_CATALOG", "SCOPE_SCHEMA",
        "SCOPE_TABLE", "SOURCE_DATA_TYPE", "IS_AUTOINCREMENT", "IS_GENERATEDCOLUMN")

      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getColumns(null, null, "pg_class", null)
      if rs.next() then
        for i <- metadataColumns.indices do
          assertEquals(i + 1, rs.findColumn(metadataColumns(i)))
      rs.close()
    }

    fixture.test(("droppedColumns" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4))

      val stmt = con.createStatement()
      stmt.execute("ALTER TABLE metadatatest DROP name")
      stmt.execute("ALTER TABLE metadatatest DROP colour")
      stmt.close()

      val dbmd = con.getMetaData()
      val rs = dbmd.getColumns(null, null, "metadatatest", null)

      assert(rs.next())
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))

      assert(rs.next())
      assertEquals("updated", rs.getString("COLUMN_NAME"))
      assertEquals(2, rs.getInt("ORDINAL_POSITION"))

      assert(rs.next())
      assertEquals("quest", rs.getString("COLUMN_NAME"))
      assertEquals(3, rs.getInt("ORDINAL_POSITION"))
      rs.close()

      val rs2 = dbmd.getColumns(null, null, "metadatatest", "quest")
      assert(rs2.next())
      assertEquals("quest", rs2.getString("COLUMN_NAME"))
      assertEquals(3, rs2.getInt("ORDINAL_POSITION"))
      assert(!rs2.next())
      rs2.close()

      val rs3 = dbmd.getFunctionColumns(null, null, "f4", null)
      assert(rs3.next())

      assert(rs3.next())
      assertEquals("id", rs3.getString(4))

      assert(rs3.next())
      assertEquals("updated", rs3.getString(4))
      rs3.close()
    }

    fixture.test(("testGetFunctionColumnsBadCatalog" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getColumns("nonsensecatalog", null, "sercoltest", null)
      assert(!rs.next())
      rs.close()
    }

    fixture.test(("serialColumns" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getColumns(null, null, "sercoltest", null)
      var rownum = 0
      while rs.next() do
        assertEquals("sercoltest", rs.getString("TABLE_NAME"))
        assertEquals(rownum + 1, rs.getInt("ORDINAL_POSITION"))
        if rownum == 0 then
          assertEquals("int4", rs.getString("TYPE_NAME"))
        else if rownum == 1 then
          assertEquals("serial", rs.getString("TYPE_NAME"))
          assert(rs.getBoolean("IS_AUTOINCREMENT"))
        else if rownum == 2 then
          assertEquals("bigserial", rs.getString("TYPE_NAME"))
          assert(rs.getBoolean("IS_AUTOINCREMENT"))
        rownum += 1
      assertEquals(3, rownum)
      rs.close()
    }

    fixture.test(("columnPrivileges" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getColumnPrivileges(null, null, "pg_statistic", null)
      assert(rs.next())
      rs.close()
      val rs2 = dbmd.getColumnPrivileges("nonsensecatalog", null, "pg_statistic", null)
      assert(!rs2.next())
      rs2.close()
    }

    fixture.test(("tablePrivileges" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getTablePrivileges(null, null, "metadatatest")

      var foundSelect = false
      while rs.next() do
        if rs.getString("GRANTEE") == TestUtil.getUser() && "SELECT" == rs.getString("PRIVILEGE") then
          foundSelect = true
      rs.close()

      assert(foundSelect,
        s"Couldn't find SELECT priv on relation metadatatest for ${TestUtil.getUser()}")
    }

    fixture.test(("viewPrivileges" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getTablePrivileges(null, null, "viewtest")

      var foundSelect = false
      while rs.next() do
        if rs.getString("GRANTEE") == TestUtil.getUser() && "SELECT" == rs.getString("PRIVILEGE") then
          foundSelect = true
      rs.close()

      assert(foundSelect,
        s"Couldn't find SELECT priv on relation viewtest for ${TestUtil.getUser()}")
    }

    fixture.test(("materializedViewPrivileges" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_3))
      TestUtil.createMaterializedView(con, "matviewtest", "SELECT id, quest FROM metadatatest")
      try
        val dbmd = con.getMetaData()
        assert(dbmd != null)
        val rs = dbmd.getTablePrivileges(null, null, "matviewtest")

        var foundSelect = false
        while rs.next() do
          if rs.getString("GRANTEE") == TestUtil.getUser() && "SELECT" == rs.getString("PRIVILEGE") then
            foundSelect = true
        rs.close()

        assert(foundSelect,
          s"Couldn't find SELECT priv on relation matviewtest for ${TestUtil.getUser()}")
      finally
        TestUtil.dropMaterializedView(con, "matviewtest")
    }

    fixture.test(("noTablePrivileges" + suffix)) { f =>
      val con = f.con
      val stmt = con.createStatement()
      stmt.execute("REVOKE ALL ON metadatatest FROM PUBLIC")
      stmt.execute("REVOKE ALL ON metadatatest FROM " + TestUtil.getUser())
      val dbmd = con.getMetaData()
      val rs = dbmd.getTablePrivileges(null, null, "metadatatest")
      assert(!rs.next())
    }

    fixture.test(("primaryKeys" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getPrimaryKeys(null, null, "pg_class")
      rs.close()
    }

    fixture.test(("indexInfo" + suffix)) { f =>
      val con = f.con
      val stmt = con.createStatement()
      stmt.execute("create index idx_id on metadatatest (id)")
      stmt.execute("create index idx_func_single on metadatatest (upper(colour))")
      stmt.execute("create unique index idx_un_id on metadatatest(id)")
      stmt.execute("create index idx_func_multi on metadatatest (upper(colour), upper(quest))")
      stmt.execute("create index idx_func_mixed on metadatatest (colour, upper(quest))")

      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getIndexInfo(null, null, "metadatatest", false, false)

      assert(rs.next())
      assertEquals("idx_un_id", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assert(!rs.getBoolean("NON_UNIQUE"))

      assert(rs.next())
      assertEquals("idx_func_mixed", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("colour", rs.getString("COLUMN_NAME"))

      assert(rs.next())
      assertEquals("idx_func_mixed", rs.getString("INDEX_NAME"))
      assertEquals(2, rs.getInt("ORDINAL_POSITION"))
      assertEquals("upper(quest)", rs.getString("COLUMN_NAME"))

      assert(rs.next())
      assertEquals("idx_func_multi", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("upper(colour)", rs.getString("COLUMN_NAME"))

      assert(rs.next())
      assertEquals("idx_func_multi", rs.getString("INDEX_NAME"))
      assertEquals(2, rs.getInt("ORDINAL_POSITION"))
      assertEquals("upper(quest)", rs.getString("COLUMN_NAME"))

      assert(rs.next())
      assertEquals("idx_func_single", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("upper(colour)", rs.getString("COLUMN_NAME"))

      assert(rs.next())
      assertEquals("idx_id", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assert(rs.getBoolean("NON_UNIQUE"))

      assert(!rs.next())

      rs.close()
    }

    fixture.test(("indexInfoColumnOrder" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getIndexInfo("nonsensecatalog", null, "metadatatest", false, false)
      assert(!rs.next())
      assertEquals(1, rs.findColumn("TABLE_CAT"))
      assertEquals(2, rs.findColumn("TABLE_SCHEM"))
      assertEquals(3, rs.findColumn("TABLE_NAME"))
      assertEquals(4, rs.findColumn("NON_UNIQUE"))
      assertEquals(5, rs.findColumn("INDEX_QUALIFIER"))
      assertEquals(6, rs.findColumn("INDEX_NAME"))
      assertEquals(7, rs.findColumn("TYPE"))
      assertEquals(8, rs.findColumn("ORDINAL_POSITION"))
      assertEquals(9, rs.findColumn("COLUMN_NAME"))
      assertEquals(10, rs.findColumn("ASC_OR_DESC"))
      assertEquals(11, rs.findColumn("CARDINALITY"))
      assertEquals(12, rs.findColumn("PAGES"))
      assertEquals(13, rs.findColumn("FILTER_CONDITION"))
      rs.close()

      val rs2 = dbmd.getIndexInfo(null, null, "metadatatest", false, false)
      assertEquals(1, rs2.findColumn("TABLE_CAT"))
      assertEquals(2, rs2.findColumn("TABLE_SCHEM"))
      assertEquals(3, rs2.findColumn("TABLE_NAME"))
      assertEquals(4, rs2.findColumn("NON_UNIQUE"))
      assertEquals(5, rs2.findColumn("INDEX_QUALIFIER"))
      assertEquals(6, rs2.findColumn("INDEX_NAME"))
      assertEquals(7, rs2.findColumn("TYPE"))
      assertEquals(8, rs2.findColumn("ORDINAL_POSITION"))
      assertEquals(9, rs2.findColumn("COLUMN_NAME"))
      assertEquals(10, rs2.findColumn("ASC_OR_DESC"))
      assertEquals(11, rs2.findColumn("CARDINALITY"))
      assertEquals(12, rs2.findColumn("PAGES"))
      assertEquals(13, rs2.findColumn("FILTER_CONDITION"))
      rs2.close()
    }

    fixture.test(("indexInfoColumnCase" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getIndexInfo(null, null, "metadatatest", false, false)
      val rsmd = rs.getMetaData()
      for i <- 1 to rsmd.getColumnCount() do
        val chars = rsmd.getColumnName(i).toCharArray()
        for j <- chars.indices do
          if Character.isAlphabetic(chars(j).toInt) then
            assert(Character.isUpperCase(chars(j)), s"Column: ${rsmd.getColumnName(i)} is not UPPER CASE")
      rs.close()
    }

    fixture.test(("notNullDomainColumn_whenCatalogAndSchemaAndColumnNameArgsEmpty_expectNoResults" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns("", "", "domaintable", "")
      assert(!rs.next())
    }

    fixture.test(("notNullDomainColumn" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns(null, null, "domaintable", null)
      assert(rs.next())
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assertEquals("NO", rs.getString("IS_NULLABLE"))
      assert(rs.next())
      assert(rs.next())
      assert(!rs.next())
    }

    fixture.test(("domainColumnSize_whenCatalogAndSchemaAndColumnNameArgsEmpty_expectNoResults" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns("", "", "domaintable", "")
      assert(!rs.next())
    }

    fixture.test(("domainColumnSize" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns(null, null, "domaintable", null)
      assert(rs.next())
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assertEquals(10, rs.getInt("COLUMN_SIZE"))
      assert(rs.next())
      assertEquals("v", rs.getString("COLUMN_NAME"))
      assertEquals(3, rs.getInt("COLUMN_SIZE"))
      assert(rs.next())
      assertEquals("f", rs.getString("COLUMN_NAME"))
      assertEquals(8, rs.getInt("COLUMN_SIZE"))
      assertEquals(3, rs.getInt("DECIMAL_DIGITS"))
    }

    fixture.test(("ascDescIndexInfo" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3))

      val stmt = con.createStatement()
      stmt.execute("CREATE INDEX idx_a_d ON metadatatest (id ASC, quest DESC)")
      stmt.close()

      val dbmd = con.getMetaData()
      val rs = dbmd.getIndexInfo(null, null, "metadatatest", false, false)

      assert(rs.next())
      assertEquals("idx_a_d", rs.getString("INDEX_NAME"))
      assertEquals("id", rs.getString("COLUMN_NAME"))
      assertEquals("A", rs.getString("ASC_OR_DESC"))

      assert(rs.next())
      assertEquals("idx_a_d", rs.getString("INDEX_NAME"))
      assertEquals("quest", rs.getString("COLUMN_NAME"))
      assertEquals("D", rs.getString("ASC_OR_DESC"))
    }

    fixture.test(("partialIndexInfo" + suffix)) { f =>
      val con = f.con
      val stmt = con.createStatement()
      stmt.execute("create index idx_p_name_id on metadatatest (name) where id > 5")
      stmt.close()

      val dbmd = con.getMetaData()
      val rs = dbmd.getIndexInfo(null, null, "metadatatest", false, false)

      assert(rs.next())
      assertEquals("idx_p_name_id", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("name", rs.getString("COLUMN_NAME"))
      assertEquals("(id > 5)", rs.getString("FILTER_CONDITION"))
      assert(rs.getBoolean("NON_UNIQUE"))

      rs.close()
    }

    fixture.test(("remarkIndexInfo" + suffix)) { f =>
      val con = f.con
      val stmt = con.createStatement()
      stmt.execute("create index idx_name on metadatatest (name)")
      stmt.execute("comment on index idx_name is 'index_comment'")
      stmt.close()

      val dbmd = con.getMetaData()
      val rs = dbmd.getIndexInfo(null, null, "metadatatest", false, false)

      assert(rs.next())
      assertEquals("idx_name", rs.getString("INDEX_NAME"))
      assertEquals(1, rs.getInt("ORDINAL_POSITION"))
      assertEquals("name", rs.getString("COLUMN_NAME"))
      assertEquals("index_comment", rs.getString("REMARKS"))

      rs.close()
    }

    fixture.test(("tableTypes" + suffix)) { f =>
      val con = f.con
      val expectedTableTypes = new ArrayList[String](Arrays.asList("FOREIGN TABLE", "INDEX", "PARTITIONED INDEX",
        "MATERIALIZED VIEW", "PARTITIONED TABLE", "SEQUENCE", "SYSTEM INDEX", "SYSTEM TABLE", "SYSTEM TOAST INDEX",
        "SYSTEM TOAST TABLE", "SYSTEM VIEW", "TABLE", "TEMPORARY INDEX", "TEMPORARY SEQUENCE", "TEMPORARY TABLE",
        "TEMPORARY VIEW", "TYPE", "VIEW"))
      val foundTableTypes = new ArrayList[String]()

      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getTableTypes()
      while rs.next() do
        val tableType = new String(rs.getBytes(1))
        foundTableTypes.add(tableType)
      rs.close()
      Collections.sort(expectedTableTypes)
      Collections.sort(foundTableTypes)
      assertEquals(expectedTableTypes, foundTableTypes,
        "The table types received from DatabaseMetaData should match the 18 expected types")
    }

    fixture.test(("funcWithoutNames" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getProcedureColumns(null, null, "f1", null)

      assert(rs.next())
      assertEquals("returnValue", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnReturn, rs.getInt(5))

      assert(rs.next())
      assertEquals("$1", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnIn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))

      assert(rs.next())
      assertEquals("$2", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnIn, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))

      assert(!rs.next())

      rs.close()
    }

    fixture.test(("funcWithNames" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getProcedureColumns(null, null, "f2", null)

      assert(rs.next())

      assert(rs.next())
      assertEquals("a", rs.getString(4))

      assert(rs.next())
      assertEquals("b", rs.getString(4))

      assert(!rs.next())

      rs.close()
    }

    fixture.test(("funcWithDirection" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getProcedureColumns(null, null, "f3", null)

      assert(rs.next())
      assertEquals("a", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnIn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))

      assert(rs.next())
      assertEquals("b", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnInOut, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))

      assert(rs.next())
      assertEquals("c", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnOut, rs.getInt(5))
      assertEquals(Types.TIMESTAMP, rs.getInt(6))

      rs.close()
    }

    fixture.test(("funcReturningComposite" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getProcedureColumns(null, null, "f4", null)

      assert(rs.next())
      assertEquals("$1", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnIn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))

      assert(rs.next())
      assertEquals("id", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnResult, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))

      assert(rs.next())
      assertEquals("name", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnResult, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))

      assert(rs.next())
      assertEquals("updated", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnResult, rs.getInt(5))
      assertEquals(Types.TIMESTAMP, rs.getInt(6))

      assert(rs.next())
      assertEquals("colour", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnResult, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))

      assert(rs.next())
      assertEquals("quest", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnResult, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))

      assert(!rs.next())
      rs.close()
    }

    fixture.test(("funcReturningTable" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4))
      val dbmd = con.getMetaData()
      val rs = dbmd.getProcedureColumns(null, null, "f5", null)
      assert(rs.next())
      assertEquals("returnValue", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnReturn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))
      assert(rs.next())
      assertEquals("i", rs.getString(4))
      assertEquals(DatabaseMetaData.procedureColumnReturn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))
      assert(!rs.next())
      rs.close()
    }

    fixture.test(("versionColumns" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getVersionColumns(null, null, "pg_class")
      rs.close()
    }

    fixture.test(("bestRowIdentifier" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getBestRowIdentifier(null, null, "bestrowid", DatabaseMetaData.bestRowSession, false)
      assert(rs.next())
      rs.close()
      val rs2 = dbmd.getBestRowIdentifier("nonsensecatalog", null, "bestrowid", DatabaseMetaData.bestRowSession, false)
      assert(!rs2.next())
      rs2.close()
    }

    fixture.test(("procedures" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)
      val rs = dbmd.getProcedures(null, null, null)
      rs.close()
    }

    fixture.test(("catalogs" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getCatalogs()
      val catalogs = new ArrayList[String]()
      while rs.next() do
        catalogs.add(rs.getString("TABLE_CAT"))
      rs.close()
      val sortedCatalogs = new ArrayList[String](catalogs)
      Collections.sort(sortedCatalogs)

      assert(catalogs.contains("test"))
      assert(catalogs.contains("postgres"))
      assertEquals(sortedCatalogs, catalogs)
    }

    fixture.test(("schemas" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      assert(dbmd != null)

      val rs = dbmd.getSchemas()
      var foundPublic = false
      var foundEmpty = false
      var foundPGCatalog = false
      var count = 0

      while rs.next() do
        val schema = rs.getString("TABLE_SCHEM")
        if "public" == schema then foundPublic = true
        else if "" == schema then foundEmpty = true
        else if "pg_catalog" == schema then foundPGCatalog = true
        count += 1
      rs.close()

      assert(count >= 2)
      assert(foundPublic)
      assert(foundPGCatalog)
      assert(!foundEmpty)
    }

    fixture.test(("escaping" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_2))
      val dbmd = con.getMetaData()
      var rs = dbmd.getTables(null, null, "a'", Array("TABLE"))
      assert(rs.next())
      rs = dbmd.getTables(null, null, "a\\\\", Array("TABLE"))
      assert(rs.next())
      rs = dbmd.getTables(null, null, "a\\", Array("TABLE"))
      assert(!rs.next())
    }

    fixture.test(("searchStringEscape" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val pattern = dbmd.getSearchStringEscape() + "_"
      val pstmt = con.prepareStatement("SELECT 'a' LIKE ?, '_' LIKE ?")
      pstmt.setString(1, pattern)
      pstmt.setString(2, pattern)
      val rs = pstmt.executeQuery()
      assert(rs.next())
      assert(!rs.getBoolean(1))
      assert(rs.getBoolean(2))
      rs.close()
      pstmt.close()
    }

    fixture.test(("getUDTQualified" + suffix)) { f =>
      val con = f.con
      var stmt: Statement = null
      try
        stmt = con.createStatement()
        stmt.execute("create schema jdbc")
        stmt.execute("create type jdbc.testint8 as (i int8)")
        val dbmd = con.getMetaData()
        var rs = dbmd.getUDTs(null, null, "jdbc.testint8", null)
        assert(rs.next())

        // pgjdbc reads every column, so a missing one fails the test
        rs.getString("TYPE_CAT")
        var schema = rs.getString("TYPE_SCHEM")
        var typeName = rs.getString("TYPE_NAME")
        rs.getString("CLASS_NAME")
        rs.getInt("DATA_TYPE")
        rs.getString("REMARKS")
        rs.getInt("BASE_TYPE")
        assertEquals("testint8", typeName, "type name ")
        assertEquals("jdbc", schema, "schema name ")

        rs = dbmd.getUDTs(TestUtil.getDatabase(), "public", "catalog.jdbc.testint8", null)
        assert(rs.next())
        rs.getString("type_cat")
        schema = rs.getString("type_schem")
        typeName = rs.getString("type_name")
        rs.getString("class_name")
        rs.getInt("data_type")
        rs.getString("remarks")
        rs.getInt("base_type")
        assertEquals("testint8", typeName, "type name ")
        assertEquals("jdbc", schema, "schema name ")
      finally
        try
          if stmt != null then stmt.close()
          stmt = con.createStatement()
          stmt.execute("drop type jdbc.testint8")
          stmt.execute("drop schema jdbc")
        catch case _: Exception => ()
    }

    fixture.test(("getUDT1" + suffix)) { f =>
      val con = f.con
      try
        val stmt = con.createStatement()
        stmt.execute("create domain testint8 as int8")
        stmt.execute("comment on domain testint8 is 'jdbc123'")
        val dbmd = con.getMetaData()
        val rs = dbmd.getUDTs(null, null, "testint8", null)
        assert(rs.next())

        rs.getString("type_cat")
        rs.getString("type_schem")
        val typeName = rs.getString("type_name")
        rs.getString("class_name")
        val dataType = rs.getInt("data_type")
        val remarks = rs.getString("remarks")
        val baseType = rs.getInt("base_type")
        assertEquals(Types.BIGINT, baseType, "base type")
        assertEquals(Types.DISTINCT, dataType, "data type")
        assertEquals("testint8", typeName, "type name ")
        assertEquals("jdbc123", remarks, "remarks")
      finally
        try
          val stmt = con.createStatement()
          stmt.execute("drop domain testint8")
        catch case _: Exception => ()
    }

    fixture.test(("getUDT2" + suffix)) { f =>
      val con = f.con
      try
        val stmt = con.createStatement()
        stmt.execute("create domain testint8 as int8")
        stmt.execute("comment on domain testint8 is 'jdbc123'")
        val dbmd = con.getMetaData()
        val rs = dbmd.getUDTs(null, null, "testint8", Array(Types.DISTINCT, Types.STRUCT))
        assert(rs.next())

        rs.getString("type_cat")
        rs.getString("type_schem")
        val typeName = rs.getString("type_name")
        rs.getString("class_name")
        val dataType = rs.getInt("data_type")
        val remarks = rs.getString("remarks")
        val baseType = rs.getInt("base_type")
        assertEquals(Types.BIGINT, baseType, "base type")
        assertEquals(Types.DISTINCT, dataType, "data type")
        assertEquals("testint8", typeName, "type name ")
        assertEquals("jdbc123", remarks, "remarks")
      finally
        try
          val stmt = con.createStatement()
          stmt.execute("drop domain testint8")
        catch case _: Exception => ()
    }

    fixture.test(("getUDT3" + suffix)) { f =>
      val con = f.con
      try
        val stmt = con.createStatement()
        stmt.execute("create domain testint8 as int8")
        stmt.execute("comment on domain testint8 is 'jdbc123'")
        val dbmd = con.getMetaData()
        val rs = dbmd.getUDTs(null, null, "testint8", Array(Types.DISTINCT))
        assert(rs.next())

        rs.getString("type_cat")
        rs.getString("type_schem")
        val typeName = rs.getString("type_name")
        rs.getString("class_name")
        val dataType = rs.getInt("data_type")
        val remarks = rs.getString("remarks")
        val baseType = rs.getInt("base_type")
        assertEquals(Types.BIGINT, baseType, "base type")
        assertEquals(Types.DISTINCT, dataType, "data type")
        assertEquals("testint8", typeName, "type name ")
        assertEquals("jdbc123", remarks, "remarks")
      finally
        try
          val stmt = con.createStatement()
          stmt.execute("drop domain testint8")
        catch case _: Exception => ()
    }

    fixture.test(("getUDT4" + suffix)) { f =>
      val con = f.con
      try
        val stmt = con.createStatement()
        stmt.execute("create type testint8 as (i int8)")
        val dbmd = con.getMetaData()
        val rs = dbmd.getUDTs(null, null, "testint8", null)
        assert(rs.next())

        rs.getString("type_cat")
        rs.getString("type_schem")
        val typeName = rs.getString("type_name")
        rs.getString("class_name")
        val dataType = rs.getInt("data_type")
        rs.getString("remarks")
        rs.getInt("base_type")
        assert(rs.wasNull(), "base type")
        assertEquals(Types.STRUCT, dataType, "data type")
        assertEquals("testint8", typeName, "type name ")
      finally
        try
          val stmt = con.createStatement()
          stmt.execute("drop type testint8")
        catch case _: Exception => ()
    }

    fixture.test(("getUDT5" + suffix)) { f =>
      val con = f.con
      try
        val stmt = con.createStatement()
        stmt.execute("create type testint8 as (i int8)")
        val dbmd = con.getMetaData()
        val rs = dbmd.getUDTs("nonsensecatalog", null, "testint8", null)
        assert(!rs.next())

        assertEquals(1, rs.findColumn("type_cat"))
        assertEquals(2, rs.findColumn("type_schem"))
        assertEquals(3, rs.findColumn("type_name"))
        assertEquals(4, rs.findColumn("class_name"))
        assertEquals(5, rs.findColumn("data_type"))
        assertEquals(6, rs.findColumn("remarks"))
        assertEquals(7, rs.findColumn("base_type"))
      finally
        try
          val stmt = con.createStatement()
          stmt.execute("drop type testint8")
        catch case _: Exception => ()
    }

    fixture.test(("types" + suffix)) { f =>
      val con = f.con
      val stringTypeList = new ArrayList[String]()
      stringTypeList.addAll(Arrays.asList("bit", "bool", "box", "bytea", "char", "cidr", "circle",
        "date", "float4", "float8", "inet", "int2", "int4", "int8", "interval", "line", "lseg",
        "macaddr", "money", "numeric", "path", "point", "polygon", "text", "time", "timestamp",
        "timestamptz", "timetz", "varbit", "varchar"))
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3) then
        stringTypeList.add("tsquery")
        stringTypeList.add("tsvector")
        stringTypeList.add("txid_snapshot")
        stringTypeList.add("uuid")
        stringTypeList.add("xml")
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_2) then
        stringTypeList.add("json")
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_4) then
        stringTypeList.add("jsonb")
        stringTypeList.add("pg_lsn")

      val dbmd = con.getMetaData()
      val rs = dbmd.getTypeInfo()
      val types = new ArrayList[String]()

      while rs.next() do
        types.add(rs.getString("TYPE_NAME"))
      for i <- 0 until stringTypeList.size() do
        val typeName = stringTypeList.get(i)
        assert(types.contains(typeName))
    }

    fixture.test(("typeInfoSigned" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getTypeInfo()
      while rs.next() do
        if "int4" == rs.getString("TYPE_NAME") then
          assert(!rs.getBoolean("UNSIGNED_ATTRIBUTE"))
        else if "float8" == rs.getString("TYPE_NAME") then
          assert(!rs.getBoolean("UNSIGNED_ATTRIBUTE"))
        else if "text" == rs.getString("TYPE_NAME") then
          assert(rs.getBoolean("UNSIGNED_ATTRIBUTE"))
    }

    fixture.test(("typeInfoQuoting" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val rs = dbmd.getTypeInfo()
      while rs.next() do
        if "int4" == rs.getString("TYPE_NAME") then
          assert(rs.getString("LITERAL_PREFIX") == null)
        else if "text" == rs.getString("TYPE_NAME") then
          assertEquals("'", rs.getString("LITERAL_PREFIX"))
          assertEquals("'", rs.getString("LITERAL_SUFFIX"))
    }

    fixture.test(("informationAboutArrayTypes_whenCatalogSchemaColumnNamePatternArgsEmpty_expectNoResults" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns("", "", "arraytable", "")
      assert(!rs.next())
    }

    fixture.test(("informationAboutArrayTypes" + suffix)) { f =>
      val dbmd = f.con.getMetaData()
      val rs = dbmd.getColumns(null, null, "arraytable", null)
      assert(rs.next())
      assertEquals("a", rs.getString("COLUMN_NAME"))
      assertEquals(5, rs.getInt("COLUMN_SIZE"))
      assertEquals(2, rs.getInt("DECIMAL_DIGITS"))
      assert(rs.next())
      assertEquals("b", rs.getString("COLUMN_NAME"))
      assertEquals(100, rs.getInt("COLUMN_SIZE"))
      assert(!rs.next())
    }

    fixture.test(("primaryKeysWithIncludeColumns_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      val tableName = "pk_include_column"
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val dbmd = con.getMetaData()
        val rs = dbmd.getPrimaryKeys("", "", tableName)
        assert(!rs.next())
    }

    fixture.test(("primaryKeysWithIncludeColumns" + suffix)) { f =>
      val con = f.con
      val tableName = "pk_include_column"
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val dbmd = con.getMetaData()
        val rs = dbmd.getPrimaryKeys(null, null, tableName)

        assert(rs.next())
        assertEquals(tableName, rs.getString("TABLE_NAME"))
        assertEquals("b", rs.getString("COLUMN_NAME"))

        assert(rs.next())
        assertEquals("d", rs.getString("COLUMN_NAME"))

        assert(!rs.next())
    }

    fixture.test(("partitionedTablesIndex_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists measurement")
        stmt.execute("CREATE TABLE measurement (logdate date not null primary key,peaktemp int,unitsales int ) PARTITION BY RANGE (logdate);")
        val dbmd = con.getMetaData()
        val rs = dbmd.getPrimaryKeys("", "", "measurement")
        assert(!rs.next())

        stmt.execute("drop table if exists measurement")
        stmt.close()
    }

    fixture.test(("partitionedTablesIndex" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists measurement")
        stmt.execute("CREATE TABLE measurement (logdate date not null primary key,peaktemp int,unitsales int ) PARTITION BY RANGE (logdate);")
        val dbmd = con.getMetaData()
        val rs = dbmd.getPrimaryKeys(null, null, "measurement")
        assert(rs.next())
        assertEquals("measurement_pkey", rs.getString(6))

        stmt.execute("drop table if exists measurement")
        stmt.close()
    }

    fixture.test(("partitionedTables_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists measurement")
        stmt.execute("CREATE TABLE measurement (logdate date not null primary key,peaktemp int,unitsales int ) PARTITION BY RANGE (logdate);")
        val dbmd = con.getMetaData()
        var rs = dbmd.getTables("", "", "measurement", Array("PARTITIONED TABLE"))
        assert(!rs.next())
        rs.close()
        rs = dbmd.getPrimaryKeys("", "", "measurement")
        assert(!rs.next())

        stmt.execute("drop table if exists measurement")
        stmt.close()
    }

    fixture.test(("partitionedTables" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v11) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists measurement")
        stmt.execute("CREATE TABLE measurement (logdate date not null primary key,peaktemp int,unitsales int ) PARTITION BY RANGE (logdate);")
        val dbmd = con.getMetaData()
        var rs = dbmd.getTables(null, null, "measurement", Array("PARTITIONED TABLE"))
        assert(rs.next())
        assertEquals("measurement", rs.getString("table_name"))
        rs.close()
        rs = dbmd.getPrimaryKeys(null, null, "measurement")
        assert(rs.next())
        assertEquals("measurement_pkey", rs.getString(6))

        stmt.execute("drop table if exists measurement")
        stmt.close()
    }

    fixture.test(("identityColumns_whenCatalogAndSchemaArgsEmpty_expectNoResults" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v10) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists test_new")
        stmt.execute("CREATE TABLE test_new (id int GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, payload text)")
        val dbmd = con.getMetaData()
        val rs = dbmd.getColumns("", "", "test_new", "id")
        assert(!rs.next())

        stmt.execute("drop table test_new")
        stmt.close()
    }

    fixture.test(("identityColumns" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v10) then
        val stmt = con.createStatement()
        stmt.execute("drop table if exists test_new")
        stmt.execute("CREATE TABLE test_new (id int GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, payload text)")
        val dbmd = con.getMetaData()
        val rs = dbmd.getColumns(null, null, "test_new", "id")
        assert(rs.next())
        assertEquals("id", rs.getString("COLUMN_NAME"))
        assert(rs.getBoolean("IS_AUTOINCREMENT"))

        stmt.execute("drop table test_new")
        stmt.close()
    }

    fixture.test(("generatedColumns" + suffix)) { f =>
      val con = f.con
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v12) then
        val dbmd = con.getMetaData()
        val rs = dbmd.getColumns(null, null, "employee", "gross_pay")
        assert(rs.next())
        assertEquals("gross_pay", rs.getString("COLUMN_NAME"))
        assert(rs.getBoolean("IS_GENERATEDCOLUMN"))
    }

    fixture.test(("getSQLKeywords" + suffix)) { f =>
      val con = f.con
      val dbmd = con.getMetaData()
      val keywords = dbmd.getSQLKeywords()

      val sql2003 = "a,abs,absolute,action,ada,add,admin,after,all,allocate,alter,always,and,any,are," +
        "array,as,asc,asensitive,assertion,assignment,asymmetric,at,atomic,attribute,attributes," +
        "authorization,avg,before,begin,bernoulli,between,bigint,binary,blob,boolean,both,breadth,by," +
        "c,call,called,cardinality,cascade,cascaded,case,cast,catalog,catalog_name,ceil,ceiling,chain," +
        "char,char_length,character,character_length,character_set_catalog,character_set_name," +
        "character_set_schema,characteristics,characters,check,checked,class_origin,clob,close," +
        "coalesce,cobol,code_units,collate,collation,collation_catalog,collation_name,collation_schema," +
        "collect,column,column_name,command_function,command_function_code,commit,committed,condition," +
        "condition_number,connect,connection_name,constraint,constraint_catalog,constraint_name," +
        "constraint_schema,constraints,constructors,contains,continue,convert,corr,corresponding,count," +
        "covar_pop,covar_samp,create,cross,cube,cume_dist,current,current_collation,current_date," +
        "current_default_transform_group,current_path,current_role,current_time,current_timestamp," +
        "current_transform_group_for_type,current_user,cursor,cursor_name,cycle,data,date,datetime_interval_code," +
        "datetime_interval_precision,day,deallocate,dec,decimal,declare,default,defaults,deferrable," +
        "deferred,defined,definer,degree,delete,dense_rank,depth,deref,derived,desc,describe," +
        "descriptor,deterministic,diagnostics,disconnect,dispatch,distinct,domain,double,drop,dynamic," +
        "dynamic_function,dynamic_function_code,each,element,else,end,end-exec,equals,escape,every," +
        "except,exception,exclude,excluding,exec,execute,exists,exp,external,extract,false,fetch,filter," +
        "final,first,float,floor,following,for,foreign,fortran,found,free,from,full,function,fusion," +
        "g,general,get,global,go,goto,grant,granted,group,grouping,having,hierarchy,hold,hour,identity," +
        "immediate,implementation,in,including,increment,indicator,initially,inner,inout,input," +
        "insensitive,insert,instance,instantiable,int,integer,intersect,intersection,interval,into," +
        "invoker,is,isolation,join,k,key,key_member,key_type,language,large,last,lateral,leading,left," +
        "length,level,like,ln,local,localtime,localtimestamp,locator,lower,m,map,match,matched,max," +
        "maxvalue,member,merge,message_length,message_octet_length,message_text,method,min,minute," +
        "minvalue,mod,modifies,module,month,more,multiset,mumps,name,names,national,natural,nchar," +
        "nclob,nesting,new,next,no,none,normalize,normalized,not,null,nullable,nullif,nulls,number," +
        "numeric,object,octet_length,octets,of,old,on,only,open,option,options,or,order,ordering," +
        "ordinality,others,out,outer,output,over,overlaps,overlay,overriding,pad,parameter,parameter_mode," +
        "parameter_name,parameter_ordinal_position,parameter_specific_catalog,parameter_specific_name," +
        "parameter_specific_schema,partial,partition,pascal,path,percent_rank,percentile_cont," +
        "percentile_disc,placing,pli,position,power,preceding,precision,prepare,preserve,primary," +
        "prior,privileges,procedure,public,range,rank,read,reads,real,recursive,ref,references," +
        "referencing,regr_avgx,regr_avgy,regr_count,regr_intercept,regr_r2,regr_slope,regr_sxx," +
        "regr_sxy,regr_syy,relative,release,repeatable,restart,result,return,returned_cardinality," +
        "returned_length,returned_octet_length,returned_sqlstate,returns,revoke,right,role,rollback," +
        "rollup,routine,routine_catalog,routine_name,routine_schema,row,row_count,row_number,rows," +
        "savepoint,scale,schema,schema_name,scope_catalog,scope_name,scope_schema,scroll,search,second," +
        "section,security,select,self,sensitive,sequence,serializable,server_name,session,session_user," +
        "set,sets,similar,simple,size,smallint,some,source,space,specific,specific_name,specifictype,sql," +
        "sqlexception,sqlstate,sqlwarning,sqrt,start,state,statement,static,stddev_pop,stddev_samp," +
        "structure,style,subclass_origin,submultiset,substring,sum,symmetric,system,system_user,table," +
        "table_name,tablesample,temporary,then,ties,time,timestamp,timezone_hour,timezone_minute,to," +
        "top_level_count,trailing,transaction,transaction_active,transactions_committed," +
        "transactions_rolled_back,transform,transforms,translate,translation,treat,trigger,trigger_catalog," +
        "trigger_name,trigger_schema,trim,true,type,uescape,unbounded,uncommitted,under,union,unique," +
        "unknown,unnamed,unnest,update,upper,usage,user,user_defined_type_catalog,user_defined_type_code," +
        "user_defined_type_name,user_defined_type_schema,using,value,values,var_pop,var_samp,varchar," +
        "varying,view,when,whenever,where,width_bucket,window,with,within,without,work,write,year,zone"

      val excludeSQL2003 = sql2003.split(",")
      val returned = keywords.split(",")
      val returnedSet = new HashSet[String](Arrays.asList(returned*))
      assertEquals(returnedSet.size(), returned.length, "Returned keywords should be unique")

      for s <- excludeSQL2003 do
        assert(!returnedSet.contains(s), s"Keyword from SQL:2003 \"$s\" found")

      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0) then
        assert(returnedSet.contains("reindex"), "reindex should be in keywords")
    }

    fixture.test(("functionColumns" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4))

      val dbmd = con.getMetaData()
      val rs = dbmd.getFunctionColumns(null, null, "f1", null)

      val rsmd = rs.getMetaData()
      assertEquals(17, rsmd.getColumnCount())
      assertEquals("FUNCTION_CAT", rsmd.getColumnName(1))
      assertEquals("FUNCTION_SCHEM", rsmd.getColumnName(2))
      assertEquals("FUNCTION_NAME", rsmd.getColumnName(3))
      assertEquals("COLUMN_NAME", rsmd.getColumnName(4))
      assertEquals("COLUMN_TYPE", rsmd.getColumnName(5))
      assertEquals("DATA_TYPE", rsmd.getColumnName(6))
      assertEquals("TYPE_NAME", rsmd.getColumnName(7))
      assertEquals("PRECISION", rsmd.getColumnName(8))
      assertEquals("LENGTH", rsmd.getColumnName(9))
      assertEquals("SCALE", rsmd.getColumnName(10))
      assertEquals("RADIX", rsmd.getColumnName(11))
      assertEquals("NULLABLE", rsmd.getColumnName(12))
      assertEquals("REMARKS", rsmd.getColumnName(13))
      assertEquals("CHAR_OCTET_LENGTH", rsmd.getColumnName(14))
      assertEquals("ORDINAL_POSITION", rsmd.getColumnName(15))
      assertEquals("IS_NULLABLE", rsmd.getColumnName(16))
      assertEquals("SPECIFIC_NAME", rsmd.getColumnName(17))

      assert(rs.next())
      assert(rs.getString(1) != null)
      assertEquals("public", rs.getString(2))
      assertEquals("f1", rs.getString(3))
      assertEquals("returnValue", rs.getString(4))
      assertEquals(DatabaseMetaData.functionReturn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))
      assertEquals("int4", rs.getString(7))
      assertEquals(0, rs.getInt(15))

      assert(rs.next())
      assert(rs.getString(1) != null)
      assertEquals("public", rs.getString(2))
      assertEquals("f1", rs.getString(3))
      assertEquals("$1", rs.getString(4))
      assertEquals(DatabaseMetaData.functionColumnIn, rs.getInt(5))
      assertEquals(Types.INTEGER, rs.getInt(6))
      assertEquals("int4", rs.getString(7))
      assertEquals(1, rs.getInt(15))

      assert(rs.next())
      assert(rs.getString(1) != null)
      assertEquals("public", rs.getString(2))
      assertEquals("f1", rs.getString(3))
      assertEquals("$2", rs.getString(4))
      assertEquals(DatabaseMetaData.functionColumnIn, rs.getInt(5))
      assertEquals(Types.VARCHAR, rs.getInt(6))
      assertEquals("varchar", rs.getString(7))
      assertEquals(2, rs.getInt(15))

      assert(!rs.next())

      rs.close()
    }

    fixture.test(("smallSerialColumns" + suffix)) { f =>
      val con = f.con
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_2))
      TestUtil.dropTable(con, "smallserial_test")
      TestUtil.createTable(con, "smallserial_test", "a smallserial")

      val dbmd = con.getMetaData()
      val rs = dbmd.getColumns(null, null, "smallserial_test", "a")
      assert(rs.next())
      assertEquals("smallserial_test", rs.getString("TABLE_NAME"))
      assertEquals("a", rs.getString("COLUMN_NAME"))
      assertEquals(Types.SMALLINT, rs.getInt("DATA_TYPE"))
      assertEquals("smallserial", rs.getString("TYPE_NAME"))
      assert(rs.getBoolean("IS_AUTOINCREMENT"))
      assertEquals("nextval('smallserial_test_a_seq'::regclass)", rs.getString("COLUMN_DEF"))
      assert(!rs.next())
      rs.close()

      TestUtil.dropTable(con, "smallserial_test")
    }

    fixture.test(("smallSerialSequenceLikeColumns" + suffix)) { f =>
      val con = f.con
      val stmt = con.createStatement()
      TestUtil.dropTable(con, "smallserial_test")
      TestUtil.dropSequence(con, "smallserial_test_a_seq")
      stmt.execute("CREATE SEQUENCE smallserial_test_a_seq;\n" +
        "CREATE TABLE smallserial_test (\n" +
        "    a smallint NOT NULL DEFAULT nextval('smallserial_test_a_seq')\n" +
        ");\n" +
        "ALTER SEQUENCE smallserial_test_a_seq OWNED BY smallserial_test.a;")

      val dbmd = con.getMetaData()
      val rs = dbmd.getColumns(null, null, "smallserial_test", "a")
      assert(rs.next())
      assertEquals("smallserial_test", rs.getString("TABLE_NAME"))
      assertEquals("a", rs.getString("COLUMN_NAME"))
      assertEquals(Types.SMALLINT, rs.getInt("DATA_TYPE"))
      if TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_2) then
        assertEquals("smallserial", rs.getString("TYPE_NAME"))
      else
        assertEquals("int2", rs.getString("TYPE_NAME"))
      assert(rs.getBoolean("IS_AUTOINCREMENT"))
      assertEquals("nextval('smallserial_test_a_seq'::regclass)", rs.getString("COLUMN_DEF"))
      assert(!rs.next())
      rs.close()

      stmt.execute("DROP TABLE smallserial_test")
      stmt.close()
    }

    fixture.test(("upperCaseMetaDataLabels" + suffix)) { f =>
      val con = f.con
      val rs = con.getMetaData().getTables(null, null, null, null)
      val rsmd = rs.getMetaData()

      assertEquals("TABLE_CAT", rsmd.getColumnName(1))
      assertEquals("TABLE_SCHEM", rsmd.getColumnName(2))
      assertEquals("TABLE_NAME", rsmd.getColumnName(3))
      assertEquals("TABLE_TYPE", rsmd.getColumnName(4))
      assertEquals("REMARKS", rsmd.getColumnName(5))
    }
