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

import java.util.Properties

/** Ported from pgjdbc's org.postgresql.jdbcurlresolver.PgServiceConfParserTest.
  *
  * pgjdbc runs it with system-stubs (@StubEnvironmentAndProperties, `Resources.with(new
  * EnvironmentVariables(...), new SystemProperties(...)).execute(...)`); here
  * tests.SystemStubs.withEnvironmentAndProperties sets and restores the same variables and
  * properties. `getClass().getResource("/pg_service...").getPath()` (or `.getFile()`, identical for
  * these file URLs) becomes the path of the same file in vendor/pgjdbc/pgjdbc/src/test/resources
  * (tests.SystemStubs.pgjdbcTestResourcePath): Scala Native has no classpath resources. The helper
  * returns null for a missing file, as getResource does, so the `assertNotNull` checks are kept.
  */
class PgServiceConfParserTests extends munit.FunSuite:

  private def resource(name: String): String =
    tests.SystemStubs.pgjdbcTestResourcePath(name).asInstanceOf[String]

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : missing
  // "PGSYSCONFDIR"                 : missing
  test("pgService11") {
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", PGEnvironment.PGSYSCONFDIR.getName(), ""),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", "/tmp/dir-nonexistent")
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("service-nonexistent")
      assert(result == null)
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : missing
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : missing
  test("pgService21") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", "/tmp/dir-nonexistent")
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("service-nonexistent")
      assert(result == null)
      result = PgServiceConfParser.getServiceProperties("empty-service1")
      assert(result != null)
      assert(result.nn.isEmpty())
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : missing
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService22") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", "/tmp/dir-nonexistent")
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result != null)
      assertEquals(result.nn.get("PGDBNAME"), "test_dbname")
      assertEquals(result.nn.get("PGHOST"), "global-test-host.test.net")
      assertEquals(result.nn.get("PGPORT"), "5433")
      assertEquals(result.nn.get("user"), "admin")
      assertEquals(result.nn.size(), 4)
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : missing
  // "PGSYSCONFDIR"                 : exist - but file itself is missing
  // <service>                      : exist
  test("pgService23") {
    val nonExistingDir = "non-existing-dir"
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", PGEnvironment.PGSYSCONFDIR.getName(), nonExistingDir),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", "/tmp/dir-nonexistent")
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result == null)
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : missing
  test("pgService31") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("service-nonexistent")
      assert(result == null)
      result = PgServiceConfParser.getServiceProperties("empty-service1")
      assert(result != null)
      assert(result.nn.isEmpty())
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : missing
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService32") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", "APPDATA", urlPath, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result != null)
      assertEquals(result.nn.get("PGDBNAME"), " test_dbname")
      assertEquals(result.nn.get("PGHOST"), "local-test-host.test.net")
      assertEquals(result.nn.get("PGPORT"), "5433")
      assertEquals(result.nn.get("user"), "admin")
      assertEquals(result.nn.size(), 4)
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : exist
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : missing
  test("pgService41") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgservicefileEnv.conf")
    assert(urlFileEnv != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), urlFileEnv, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("service-nonexistent")
      assert(result == null)
      result = PgServiceConfParser.getServiceProperties("empty-service1")
      assert(result != null)
      assert(result.nn.isEmpty())
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : exist
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService42") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgservicefileEnv.conf")
    assert(urlFileEnv != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), urlFileEnv, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result != null)
      assertEquals(result.nn.get("PGDBNAME"), "test_dbname")
      assertEquals(result.nn.get("PGHOST"), "pgservicefileEnv-test-host.test.net")
      assertEquals(result.nn.get("PGPORT"), "5433")
      assertEquals(result.nn.get("user"), "admin")
      assertEquals(result.nn.get("sslmode"), "disable")
      assertEquals(result.nn.size(), 5)
    }
  }

  // "org.postgresql.pgservicefile" : missing
  // "PGSERVICEFILE"                : exist - but file itself is missing
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService43") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val nonExistingFile = "non-existing-file.conf"
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), nonExistingFile, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result == null)
    }
  }

  // "org.postgresql.pgservicefile" : exist
  // "PGSERVICEFILE"                : exist
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : missing
  test("pgService51") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgservicefileEnv.conf")
    assert(urlFileEnv != null)
    val urlFileProps = resource("/pg_service/pgservicefileProps.conf")
    assert(urlFileProps != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), urlFileEnv, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), urlFileProps, "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("service-nonexistent")
      assert(result == null)
      result = PgServiceConfParser.getServiceProperties("empty-service1")
      assert(result != null)
      assert(result.nn.isEmpty())
    }
  }

  // "org.postgresql.pgservicefile" : exist
  // "PGSERVICEFILE"                : exist
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService52") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgservicefileEnv.conf")
    assert(urlFileEnv != null)
    val urlFileProps = resource("/pg_service/pgservicefileProps.conf")
    assert(urlFileProps != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), urlFileEnv, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), urlFileProps, "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result != null)
      assertEquals(result.nn.get("PGDBNAME"), "test_dbname")
      assertEquals(result.nn.get("PGHOST"), "pgservicefileProps-test-host.test.net")
      assertEquals(result.nn.get("PGPORT"), "5433")
      assertEquals(result.nn.get("user"), "admin")
      assertEquals(result.nn.size(), 4)
    }
  }

  // "org.postgresql.pgservicefile" : exist - but file itself is missing
  // "PGSERVICEFILE"                : exist
  // ".pg_service.conf"             : exist
  // "PGSYSCONFDIR"                 : exist
  // <service>                      : exist
  test("pgService53") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    val urlFileEnv = resource("/pg_service/pgservicefileEnv.conf")
    assert(urlFileEnv != null)
    val nonExistingFile = "non-existing-file.conf"
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), urlFileEnv, PGEnvironment.PGSYSCONFDIR.getName(), urlPath),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), nonExistingFile, "user.home", urlPath)
    ) {
      var result: Properties | Null = PgServiceConfParser.getServiceProperties("test-service1")
      assert(result == null)
    }
  }

  // resource content read tests
  test("pgService61") {
    val urlPath = resource("/pg_service")
    assert(urlPath != null)
    withEnvironmentAndProperties(
        Seq(PGEnvironment.PGSERVICEFILE.getName(), "", "APPDATA", urlPath, PGEnvironment.PGSYSCONFDIR.getName(), ""),
        Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), "", "user.home", urlPath)
    ) {
      var result: Properties | Null = null
      // fail if there is space between key and equal sign
      result = PgServiceConfParser.getServiceProperties("fail-case-1")
      assert(result == null)
      // service name is case-sensitive
      result = PgServiceConfParser.getServiceProperties("fail-case-2")
      assert(result == null)
      // service name is case-sensitive
      result = PgServiceConfParser.getServiceProperties("fail-case-2")
      assert(result == null)
      // invalid line in the section
      result = PgServiceConfParser.getServiceProperties("fail-case-3")
      assert(result == null)
      // service name: space before and after name becomes part of name
      result = PgServiceConfParser.getServiceProperties(" success-case-3 ")
      assert(result != null)
      assertEquals(result.nn.get("PGHOST"), "local-somehost3")
      assertEquals(result.nn.size(), 1)
      // service name: space inside name is part of name
      result = PgServiceConfParser.getServiceProperties("success case 4")
      assert(result != null)
      assertEquals(result.nn.get("PGHOST"), "local-somehost4")
      assertEquals(result.nn.size(), 1)
    }
  }
