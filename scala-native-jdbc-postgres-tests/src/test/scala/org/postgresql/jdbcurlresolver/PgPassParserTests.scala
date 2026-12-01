/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbcurlresolver

import org.postgresql.PGEnvironment

import tests.SystemStubs.withEnvironmentAndProperties

/** Ported from pgjdbc's org.postgresql.jdbcurlresolver.PgPassParserTest.
  *
  * pgjdbc runs it with system-stubs (@StubEnvironmentAndProperties, `Resources.with(new
  * EnvironmentVariables(...), new SystemProperties(...)).execute(...)`); here
  * tests.SystemStubs.withEnvironmentAndProperties sets and restores the same variables and
  * properties. `getClass().getResource("/pg_service...").getPath()` (or `.getFile()`, identical for
  * these file URLs) becomes the path of the same file in vendor/pgjdbc/pgjdbc/src/test/resources
  * (tests.SystemStubs.pgjdbcTestResourcePath): Scala Native has no classpath resources. The helper
  * returns null for a missing file, as getResource does, so the `assertNotNull` checks are kept.
  */
class PgPassParserTests extends munit.FunSuite:

  private def resource(name: String): String =
    tests.SystemStubs.pgjdbcTestResourcePath(name).asInstanceOf[String]

  // "org.postgresql.pgpassfile" : missing
  // "PGPASSFILE"                : missing
  // ".pgpass"                   : missing
  test("getPassword11") {
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), "", "APPDATA", "/tmp/dir-nonexistent"),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), "", "user.home", "/tmp/dir-nonexistent")
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost", "5432", "postgres", "postgres")
      assert(result == null)
    }
  }

  // "org.postgresql.pgpassfile" : missing
  // "PGPASSFILE"                : missing
  // ".pgpass"                   : exist
  // <password line>             : exist
  test("getPassword22") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), "", "APPDATA", urlPath ),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost", "5432", "postgres",
          "postgres")
      assertEquals(result, "postgres1")
      result = PgPassParser.getPassword("localhost2", "5432", "postgres", "postgres")
      assertEquals(result, "postgres\\")
      result = PgPassParser.getPassword("localhost3", "5432", "postgres", "postgres")
      assertEquals(result, "postgres:")
      result = PgPassParser.getPassword("localhost4", "5432", "postgres", "postgres")
      assertEquals(result, "postgres1:")
      result = PgPassParser.getPassword("localhost5", "5432", "postgres", "postgres")
      assertEquals(result, "postgres5")
      result = PgPassParser.getPassword("localhost6", "5432", "postgres", "postgres")
      assertEquals(result, "post\\gres\\")
      result = PgPassParser.getPassword("localhost7", "5432", "postgres", "postgres")
      assertEquals(result, " ab cd")
      result = PgPassParser.getPassword("localhost8", "5432", "postgres", "postgres")
      assertEquals(result, "")
      //
      result = PgPassParser.getPassword("::1", "1234", "colon:db", "colon:user")
      assertEquals(result, "pass:pass")
      result = PgPassParser.getPassword("::1", "12345", "colon:db", "colon:user")
      assertEquals(result, "pass:pass1")
      result = PgPassParser.getPassword("::1", "1234", "slash\\db", "slash\\user")
      assertEquals(result, "pass\\pass")
      result = PgPassParser.getPassword("::1", "12345", "slash\\db", "slash\\user")
      assertEquals(result, "pass\\pass1")
      //
      result = PgPassParser.getPassword("any", "5432", "postgres", "postgres")
      assertEquals(result, "anyhost5")
      result = PgPassParser.getPassword("localhost11", "9999", "postgres", "postgres")
      assertEquals(result, "anyport5")
      result = PgPassParser.getPassword("localhost12", "5432", "anydb", "postgres")
      assertEquals(result, "anydb5")
      result = PgPassParser.getPassword("localhost13", "5432", "postgres", "anyuser")
      assertEquals(result, "anyuser5")
      //
      result = PgPassParser.getPassword("anyhost", "6544", "anydb", "anyuser")
      assertEquals(result, "absolute-any")
    }
  }

  // "org.postgresql.pgpassfile" : missing
  // "PGPASSFILE"                : exist
  // ".pgpass"                   : exist
  // <password line>             : missing
  test("getPassword31") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgpassfileEnv.conf")
    assert(urlFileEnv != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), urlFileEnv, "APPDATA", urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost-missing", "5432", "postgres1", "postgres2")
      assert(result == null)
    }
  }

  // "org.postgresql.pgpassfile" : missing
  // "PGPASSFILE"                : exist
  // ".pgpass"                   : exist
  // <password line>             : exist
  test("getPassword32") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgpassfileEnv.conf")
    assert(urlFileEnv != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), urlFileEnv, "APPDATA", urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost", "5432", "postgres1",
          "postgres2")
      assertEquals(result, "postgres3")
    }
  }

  // "org.postgresql.pgpassfile" : exist
  // "PGPASSFILE"                : exist
  // ".pgpass"                   : exist
  // <password line>             : missing
  test("getPassword41") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgpassfileEnv.conf")
    assert(urlFileEnv != null)
    val urlFileProps = resource("/pg_service/pgpassfileProps.conf")
    assert(urlFileProps != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), urlFileEnv, "APPDATA", urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost-missing", "5432", "postgres1", "postgres2")
      assert(result == null)
    }
  }

  // "org.postgresql.pgpassfile" : exist
  // "PGPASSFILE"                : exist
  // ".pgpass"                   : exist
  // <password line>             : exist
  test("getPassword42") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgpassfileEnv.conf")
    assert(urlFileEnv != null)
    val urlFileProps = resource("/pg_service/pgpassfileProps.conf")
    assert(urlFileProps != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGPASSFILE.getName(), urlFileEnv, "APPDATA", urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName(), urlFileProps, "user.home", urlPath)
    ) {
      var result: String | Null = PgPassParser.getPassword("localhost77", "5432", "any", "postgres11")
      assertEquals(result, "postgres22")
      result = PgPassParser.getPassword("localhost888", "5432", "any", "postgres11")
      assert(result == null)
      result = PgPassParser.getPassword("localhost999", "5432", "any", "postgres11")
      assert(result == null)
    }
  }
