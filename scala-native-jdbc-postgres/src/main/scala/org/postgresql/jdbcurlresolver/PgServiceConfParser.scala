/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbcurlresolver

import org.postgresql.{PGEnvironment, PGProperty}
import org.postgresql.util.{OSUtil, PGPropertyUtil}
import org.postgresql.util.internal.FileUtils
import org.virtuslab.jdbc.postgres.internal.Environment

import java.io.{BufferedReader, File, IOException, InputStream, InputStreamReader, Reader}
import java.net.{MalformedURLException, URL}
import java.nio.charset.StandardCharsets
import java.util.{Arrays, Properties, Set as JSet}
import java.util.logging.{Level, Logger}
import java.util.stream.Collectors

import scala.util.Using
import scala.util.boundary
import scala.util.boundary.break

/** helps to read Connection Service File.
  * https://www.postgresql.org/docs/current/libpq-pgservice.html
  */
class PgServiceConfParser private (
    private val serviceName: String,
    // Not in pgjdbc: where environment variables come from (see Environment)
    private val env: Environment
) {

  private var ignoreIfOpenFails: Boolean = true

  private def findServiceDescription(): Properties | Null = boundary {
    val resourceName = findPgServiceConfResourceName()
    if (resourceName == null) {
      break(null)
    }
    //
    var result: Properties | Null = null
    try {
      Using.resource(PgServiceConfParser.openInputStream(resourceName)) { inputStream =>
        result = parseInputStream(inputStream)
      }
    } catch {
      case e: IOException =>
        val level = if (ignoreIfOpenFails) Level.FINE else Level.WARNING
        PgServiceConfParser.LOGGER.log(
          level,
          "Failed to handle resource [{0}] with error [{1}]",
          Array[AnyRef](resourceName, e.getMessage())
        )
    }
    //
    result
  }

  // choose resource where to search for service description
  private def findPgServiceConfResourceName(): String | Null = boundary {
    // default file name
    val pgServiceConfFileDefaultName = PGEnvironment.PGSERVICEFILE.getDefaultValue()

    // if there is value, use it - 1st priority
    {
      val propertyName = PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName()
      val resourceName = System.getProperty(propertyName)
      if (resourceName != null && !resourceName.trim().isEmpty()) {
        this.ignoreIfOpenFails = false
        PgServiceConfParser.LOGGER.log(
          Level.FINE,
          "Value [{0}] selected from property [{1}]",
          Array[AnyRef](resourceName, propertyName)
        )
        break(resourceName)
      }
    }

    // if there is value, use it - 2nd priority
    {
      val envVariableName = PGEnvironment.PGSERVICEFILE.getName()
      val resourceName = env.getenv(envVariableName)
      if (resourceName != null && !resourceName.trim().isEmpty()) {
        this.ignoreIfOpenFails = false
        PgServiceConfParser.LOGGER.log(
          Level.FINE,
          "Value [{0}] selected from environment variable [{1}]",
          Array[AnyRef](resourceName, envVariableName)
        )
        break(resourceName)
      }
    }

    /*
     if file in user home is readable, use it, otherwise continue - 3rd priority
     in the case that the file is in the user home directory it is prepended with '.'
     */
    {
      val resourceName = "." + pgServiceConfFileDefaultName
      val resourceFile = new File(OSUtil.getUserConfigRootDirectory(env), resourceName)
      if (resourceFile.canRead()) {
        PgServiceConfParser.LOGGER.log(
          Level.FINE,
          "Value [{0}] selected because file exist in user home directory",
          Array[AnyRef](resourceFile.getAbsolutePath())
        )
        break(resourceFile.getAbsolutePath())
      }
    }

    // if there is value, use it - 4th priority
    {
      val envVariableName = PGEnvironment.PGSYSCONFDIR.getName()
      val pgSysconfDir = env.getenv(envVariableName)
      if (pgSysconfDir != null && !pgSysconfDir.trim().isEmpty()) {
        val resourceName = pgSysconfDir + File.separator + pgServiceConfFileDefaultName
        PgServiceConfParser.LOGGER.log(
          Level.FINE,
          "Value [{0}] selected using environment variable [{1}]",
          Array[AnyRef](resourceName, envVariableName)
        )
        break(resourceName)
      }
    }
    // otherwise null
    PgServiceConfParser.LOGGER.log(Level.FINE, "Value for resource [{0}] not found", pgServiceConfFileDefaultName)
    null
  }

  /*
  # Requirements for stream handling (have to match with libpq behaviour)
  #
  # space around line is removed
  #   Line: "   host=my-host    "
  #   equal to : "host=my-host"
  # keys are case sensitive
  #   Line: "host=my-host"
  #   not equal to : "HOST=my-host"
  # keys are limited with values described in enum PGEnvironment field name
  #   key is invalid: "my-host=my-host"
  # unexpected keys produce error
  #   Example: "my-host=my-host"
  #   Example: "HOST=my-host"
  # space before equal sign becomes part of key
  #   Line: "host =my-host"
  #   key equals: "host "
  # space after equal sign becomes part of value
  #   Line: "host= my-host"
  #   key equals: " my-host"
  # in case of duplicate section - first entry counts
  #   Line: "[service-one]"
  #   Line: "host=host-one"
  #   Line: "[service-two]"
  #   Line: "host=host-two"
  #   --> section-one is selected
  # in case of duplicate key - first entry counts
  #   Line: "[service-one]"
  #   Line: "host=host-one"
  #   Line: "host=host-two"
  #   --> host-one is selected
  # service name is case sensitive
  #   Line: "[service-one]"
  #   Line: "[service-ONE]"
  #   --> these are unique service names
  # whatever is between brackets is considered as service name (including space)
  #   Line: "[ service-ONE]"
  #   Line: "[service-ONE ]"
  #   Line: "[service ONE]"
  #   --> these are unique service names
   */
  @throws[IOException]
  private def parseInputStream(inputStream: InputStream): Properties | Null = {
    // build set of allowed keys
    val allowedServiceKeys: JSet[String] = Arrays
      .stream(PGProperty.values)
      .map[String](_.getName())
      .map[String](PGPropertyUtil.translatePGPropertyToPGService(_))
      .collect(Collectors.toSet[String]())

    //
    val result = new Properties()
    var isFound = false
    // Java returns null from inside try-with-resources; a boundary.Break crossing Using would
    // suppress a close() IOException, so a flag stops the loop and null is returned after closing.
    var failed = false
    Using.resource(new InputStreamReader(inputStream, StandardCharsets.UTF_8): Reader) { reader =>
      Using.resource(new BufferedReader(reader)) { br =>
        //
        var originalLine: String | Null = null
        var line: String = null
        var lineNumber = 0
        var stopProcessing = false
        while (!stopProcessing && { originalLine = br.readLine(); originalLine != null }) {
          lineNumber += 1
          // remove spaces around it
          line = originalLine.nn.trim()
          // skip if empty line or starts with comment sign
          if (line.isEmpty() || line.startsWith("#")) {
            // continue
          } else {
            // find first equal sign
            val indexOfEqualSign = line.indexOf("=")
            // is it section start?
            if (line.startsWith("[") && line.endsWith("]")) {
              // stop processing if section with correct name was found already
              if (isFound) {
                stopProcessing = true
              } else {
                // get name of section
                val sectionName = line.substring(1, line.length() - 1)
                // if match then mark it as section is found
                if (serviceName.equals(sectionName)) {
                  isFound = true
                }
              }
            } else if (!isFound) {
              // skip further processing until section is found
            } else if (indexOfEqualSign > 1) {
              // get key and value
              val key = line.substring(0, indexOfEqualSign)
              val value = line.substring(indexOfEqualSign + 1)
              // check key against set of allowed keys
              if (!allowedServiceKeys.contains(key)) {
                // log list of allowed keys
                val allowedValuesCommaSeparated =
                  allowedServiceKeys.stream().sorted().collect(Collectors.joining(","))
                PgServiceConfParser.LOGGER.log(
                  Level.SEVERE,
                  "Got invalid key: line number [{0}], value [{1}], allowed "
                    + "values [{2}]",
                  Array[AnyRef](Integer.valueOf(lineNumber), originalLine, allowedValuesCommaSeparated)
                )
                // stop processing because of invalid key
                failed = true
                stopProcessing = true
              } else if (!value.isEmpty()) {
                // ignore line if value is missing
                // ignore line having duplicate key, otherwise store key-value pair
                result.putIfAbsent(PGPropertyUtil.translatePGServiceToPGProperty(key), value)
              }
            } else {
              // if not equal sign then stop processing because of invalid syntax
              PgServiceConfParser.LOGGER.log(
                Level.WARNING,
                "Not valid line: line number [{0}], value [{1}]",
                Array[AnyRef](Integer.valueOf(lineNumber), originalLine)
              )
              failed = true
              stopProcessing = true
            }
          }
        }
      }
    }
    // null means failure - service is not found
    if (failed) null else if (isFound) result else null
  }
}

object PgServiceConfParser {

  private val LOGGER: Logger = Logger.getLogger(classOf[PgServiceConfParser].getName())

  /** Read pg_service.conf resource
    *
    * @param serviceName service name to search for
    * @return key value pairs
    */
  def getServiceProperties(serviceName: String): Properties | Null =
    getServiceProperties(serviceName, Environment.system)

  /** Not in pgjdbc: `getServiceProperties` reading `PGSERVICEFILE`, `PGSYSCONFDIR` (and `APPDATA` on Windows)
    * from `env`, so tests can pass their own environment instead of changing the process's (see Environment
    * for why).
    */
  def getServiceProperties(serviceName: String, env: Environment): Properties | Null = {
    val pgServiceConfParser = new PgServiceConfParser(serviceName, env)
    pgServiceConfParser.findServiceDescription()
  }

  // open URL or File
  @throws[IOException]
  private def openInputStream(resourceName: String): InputStream = {

    try {
      val url = new URL(resourceName)
      url.openStream()
    } catch {
      case ex: MalformedURLException =>
        // try file
        val file = new File(resourceName)
        FileUtils.newBufferedInputStream(file)
    }
  }
}
