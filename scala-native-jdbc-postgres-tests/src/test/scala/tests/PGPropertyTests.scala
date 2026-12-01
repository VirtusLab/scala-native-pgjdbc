/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.DriverPropertyInfo
import java.util.{ArrayList, Locale, Properties, TreeMap}

import org.postgresql.Driver
import org.postgresql.PGProperty
import org.postgresql.ds.PGSimpleDataSource
import org.postgresql.ds.common.BaseDataSource
import org.postgresql.jdbc.AutoSave
import org.postgresql.util.URLCoder

/** Ported from pgjdbc's jdbc2/PGPropertyTest.java. */
class PGPropertyTests extends munit.FunSuite:

  // Some tests modify the "ssl" system property. Store/restore it.
  private var bootSSLPropertyValue: String = _

  override def beforeEach(context: BeforeEach): Unit =
    bootSSLPropertyValue = System.getProperty("ssl")

  override def afterEach(context: AfterEach): Unit =
    if bootSSLPropertyValue == null then
      System.getProperties().remove("ssl")
    else
      System.setProperty("ssl", bootSSLPropertyValue)

  // --- getSetAllProperties ---
  test("getSetAllProperties - get and set all default values and choices") {
    val properties = new Properties()
    for property <- PGProperty.values do
      val value = property.getOrDefault(properties)
      assertEquals(value, property.getDefaultValue())

      property.set(properties, value)
      assertEquals(property.getOrDefault(properties), value)

      if property.getChoices() != null && property.getChoices().length > 0 then
        for choice <- property.getChoices() do
          property.set(properties, choice)
          assertEquals(property.getOrDefault(properties), choice)
  }

  // --- sortOrder ---
  test("sortOrder - PGProperty names should be sorted in ascending order") {
    var prevName: String = null
    for property <- PGProperty.values do
      val name = property.name()
      if prevName != null then
        assert(
          name.compareTo(prevName) > 0,
          s"PGProperty names should be sorted in ascending order: $name < $prevName"
        )
      prevName = name
  }

  // --- enumConstantNaming ---
  test("enumConstantNaming - enum constant naming follows underlying property naming") {
    for property <- PGProperty.values do
      val enumName = property.name().replaceAll("_", "")
      assertEquals(
        enumName.toLowerCase(Locale.ROOT),
        property.getName().toLowerCase(Locale.ROOT),
        s"Naming of the enum constant [${property.name()}] should follow the naming of its underlying property [${property.getName()}] in PGProperty"
      )
  }

  // --- driverGetPropertyInfo ---
  test("driverGetPropertyInfo - driver returns correct property info from URL") {
    val driver = new Driver()
    val infos = driver.getPropertyInfo(
      "jdbc:postgresql://localhost/test?user=fred&password=secret&ssl=true",
      new Properties()
    )
    for info <- infos do
      if "user" == info.name then
        assertEquals(info.value, "fred")
      else if "password" == info.name then
        assertEquals(info.value, "secret")
      else if "ssl" == info.name then
        assertEquals(info.value, "true")
  }

  // --- dataSourceProperties ---
  test("dataSourceProperties - datasource has getter and setter for all properties") {
    val dataSource = new PGSimpleDataSource()
    // pgjdbc: BeanInfo info = Introspector.getBeanInfo(dataSource.getClass()). Scala Native has no
    // java.beans, so the properties come from PlatformTestAccess (Introspector on the JVM, a
    // compile-time macro on Native); see BeanProperty.
    val info = PlatformTestAccess.beanProperties[PGSimpleDataSource]

    // index PropertyDescriptors by name
    val propertyDescriptors = new TreeMap[String, BeanProperty](String.CASE_INSENSITIVE_ORDER)
    for pd <- info do
      propertyDescriptors.put(pd.name, pd)

    // test for the existence of all read methods (getXXX/isXXX) and write methods (setXXX)
    for property <- PGProperty.values do
      if !property.getName().startsWith("PG") && property != PGProperty.SERVICE then
        assert(
          propertyDescriptors.containsKey(property.getName()),
          s"Missing getter/setter for property [${property.getName()}] in [${classOf[BaseDataSource]}]"
        )
        assert(
          propertyDescriptors.get(property.getName()).readMethod != null,
          s"No getter for property [${property.getName()}] in [${classOf[BaseDataSource]}]"
        )
        assert(
          propertyDescriptors.get(property.getName()).writeMethod != null,
          s"No setter for property [${property.getName()}] in [${classOf[BaseDataSource]}]"
        )

    // test readability/writability of default value
    for property <- PGProperty.values do
      if !property.getName().startsWith("PG") && property != PGProperty.SERVICE then
        val propertyValue =
          propertyDescriptors.get(property.getName()).readMethod.nn(dataSource)
        propertyDescriptors.get(property.getName()).writeMethod.nn(dataSource, propertyValue)
  }

  // --- overWriteDSProperties ---
  test("overWriteDSProperties - setURL does not overwrite autosave") {
    val dataSource = new PGSimpleDataSource()
    dataSource.setAutosave(AutoSave.CONSERVATIVE)
    dataSource.setURL("jdbc:postgresql://localhost:5432/postgres")
    assert(dataSource.getAutosave() eq AutoSave.CONSERVATIVE)
  }

  // --- isPresentWithParseURLResult ---
  test("isPresentWithParseURLResult - isPresent returns correct result") {
    val givenProperties = new Properties()
    givenProperties.setProperty("user", TestUtil.getUser())
    givenProperties.setProperty("password", TestUtil.getPassword())

    val sysProperties = System.getProperties()
    sysProperties.remove("ssl")
    // pgjdbc: System.setProperties(sysProperties). Scala Native's javalib has no setProperties; see
    // PlatformTestAccess.setSystemProperties.
    PlatformTestAccess.setSystemProperties(sysProperties)
    var parsedProperties = Driver.parseURL(TestUtil.getURL(), givenProperties)
    assert(
      !PGProperty.SSL.isPresent(parsedProperties),
      "SSL property should not be present"
    )

    System.setProperty("ssl", "true")
    givenProperties.setProperty("ssl", "true")
    parsedProperties = Driver.parseURL(TestUtil.getURL(), givenProperties)
    assert(
      PGProperty.SSL.isPresent(parsedProperties),
      "SSL property should be present"
    )

    givenProperties.setProperty("ssl", "anotherValue")
    parsedProperties = Driver.parseURL(TestUtil.getURL(), givenProperties)
    assert(
      PGProperty.SSL.isPresent(parsedProperties),
      "SSL property should be present"
    )

    val sep = if TestUtil.getURL().contains("?") then "&" else "?"
    parsedProperties = Driver.parseURL(TestUtil.getURL() + sep + "ssl=true", null)
    assert(
      PGProperty.SSL.isPresent(parsedProperties),
      "SSL property should be present"
    )
  }

  // --- presenceCheck ---
  test("presenceCheck - isPresent works correctly") {
    val empty = new Properties()
    val value = PGProperty.READ_ONLY.getOrDefault(empty)
    assert(value != null, "default value should not be null")
    assert(!PGProperty.READ_ONLY.isPresent(empty), "READ_ONLY should not be present in empty properties")
  }

  // --- encodedUrlValues ---
  test("encodedUrlValues - encoded URL values are decoded correctly") {
    val databaseName = "d&a%ta+base"
    val userName = "&u%ser"
    val password = "p%a&s^s#w!o@r*"
    val url = "jdbc:postgresql://"
      + "localhost" + ":" + 5432 + "/"
      + URLCoder.encode(databaseName)
      + "?user=" + URLCoder.encode(userName)
      + "&password=" + URLCoder.encode(password)
    val parsed = Driver.parseURL(url, new Properties())
    assertEquals(PGProperty.PG_DBNAME.getOrDefault(parsed), databaseName, "database")
    assertEquals(PGProperty.USER.getOrDefault(parsed), userName, "user")
    assertEquals(PGProperty.PASSWORD.getOrDefault(parsed), password, "password")
  }

  // --- lowerCamelCase ---
  test("lowerCamelCase - property names follow lowerCamelCase convention") {
    // Legacy properties excluded for backward compatibility
    val excluded = new ArrayList[String]()
    excluded.add("LOG_LEVEL")
    excluded.add("PREPARED_STATEMENT_CACHE_SIZE_MIB")
    excluded.add("DATABASE_METADATA_CACHE_FIELDS_MIB")
    excluded.add("STRING_TYPE")
    excluded.add("SSL_MODE")
    excluded.add("SSL_FACTORY")
    excluded.add("SSL_FACTORY_ARG")
    excluded.add("SSL_HOSTNAME_VERIFIER")
    excluded.add("SSL_CERT")
    excluded.add("SSL_KEY")
    excluded.add("SSL_ROOT_CERT")
    excluded.add("SSL_PASSWORD")
    excluded.add("SSL_PASSWORD_CALLBACK")
    excluded.add("APPLICATION_NAME")
    excluded.add("GSS_LIB")
    excluded.add("REWRITE_BATCHED_INSERTS")

    for property <- PGProperty.values do
      if !property.name().startsWith("PG") then
        val words = property.name().split("_")
        if words.length == 1 then
          assertEquals(property.getName(), words(0).toLowerCase(Locale.ROOT))
        else
          if !excluded.contains(property.name()) then
            var word = ""
            for i <- 0 until words.length do
              if i == 0 then
                word = words(i).toLowerCase(Locale.ROOT)
              else
                word += words(i).substring(0, 1).toUpperCase(Locale.ROOT) + words(i).substring(1).toLowerCase(Locale.ROOT)
            assertEquals(property.getName(), word)
  }

  // --- encodedUrlValuesFromDataSource ---
  test("encodedUrlValuesFromDataSource - datasource encodes URL values correctly") {
    val databaseName = "d&a%ta+base"
    val userName = "&u%ser"
    val password = "p%a&s^s#w!o@r*"
    val applicationName = "Laurel&Hardy=Best?Yes"
    val dataSource = new PGSimpleDataSource()

    dataSource.setDatabaseName(databaseName)
    dataSource.setUser(userName)
    dataSource.setPassword(password)
    dataSource.setApplicationName(applicationName)

    val parsed = Driver.parseURL(dataSource.getURL(), new Properties())
    assertEquals(PGProperty.PG_DBNAME.getOrDefault(parsed), databaseName, "database")
    // datasources do not pass username and password as URL parameters
    assert(!PGProperty.USER.isPresent(parsed), "user")
    assert(!PGProperty.PASSWORD.isPresent(parsed), "password")
    assertEquals(PGProperty.APPLICATION_NAME.getOrDefault(parsed), applicationName, "APPLICATION_NAME")
  }
