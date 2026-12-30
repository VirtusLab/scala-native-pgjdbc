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
import org.postgresql.util.OSUtil
import org.postgresql.util.internal.FileUtils
import org.virtuslab.jdbc.postgres.internal.Environment

import java.io.{BufferedReader, File, IOException, InputStream, InputStreamReader, Reader}
import java.net.{MalformedURLException, URL}
import java.nio.charset.StandardCharsets
import java.util.logging.{Level, Logger}

import scala.util.Using
import scala.util.boundary
import scala.util.boundary.break

/** helps to read Password File.
  * https://www.postgresql.org/docs/current/libpq-pgpass.html
  */
class PgPassParser private (
    //
    private val hostname: String,
    private val port: String,
    private val database: String,
    private val user: String,
    // Not in pgjdbc: where environment variables come from (see Environment)
    private val env: Environment
) {

  private def findPassword(): String | Null = boundary {
    val resourceName = PgPassParser.findPgPasswordResourceName(env)
    if (resourceName == null) {
      break(null)
    }
    //
    var result: String | Null = null
    try {
      Using.resource(PgPassParser.openInputStream(resourceName)) { inputStream =>
        result = parseInputStream(inputStream)
      }
    } catch {
      case e: IOException =>
        PgPassParser.LOGGER.log(
          Level.FINE,
          "Failed to handle resource [{0}] with error [{1}]",
          Array[AnyRef](resourceName, e.getMessage())
        )
    }
    //
    result
  }

  //
  @throws[IOException]
  private def parseInputStream(inputStream: InputStream): String | Null = {
    //
    var result: String | Null = null
    Using.resource(new InputStreamReader(inputStream, StandardCharsets.UTF_8): Reader) { reader =>
      Using.resource(new BufferedReader(reader)) { br =>
        //
        var line: String | Null = br.readLine()
        var currentLine = 0
        var done = false
        while (!done && line != null) {
          currentLine += 1
          if (line.trim().isEmpty()) {
            // skip empty lines
          } else if (line.startsWith("#")) {
            // skip lines with comments
          } else {
            // analyze line, accept first matching line
            result = evaluateLine(line, currentLine)
            if (result != null) {
              done = true
            }
          }
          if (!done) {
            line = br.readLine()
          }
        }
      }
    }
    //
    result
  }

  //
  private def evaluateLine(fullLine: String, currentLine: Int): String | Null = {
    var line: String | Null = fullLine
    var result: String | Null = null
    // check match
    if ({ line = PgPassParser.checkForPattern(line.nn, hostname); line != null }
      && { line = PgPassParser.checkForPattern(line.nn, port); line != null }
      && { line = PgPassParser.checkForPattern(line.nn, database); line != null }
      && { line = PgPassParser.checkForPattern(line.nn, user); line != null }) {
      // use remaining line to get password
      result = PgPassParser.extractPassword(line.nn)
      val lineWithoutPassword = fullLine.substring(0, fullLine.length() - line.nn.length())
      PgPassParser.LOGGER.log(
        Level.FINE,
        "Matching line number [{0}] with value prefix [{1}] found for input [{2}:{3}:{4}:{5}]",
        Array[AnyRef](Integer.valueOf(currentLine), lineWithoutPassword, hostname, port, database, user)
      )
    }
    //
    result
  }
}

object PgPassParser {

  private val LOGGER: Logger = Logger.getLogger(classOf[PgPassParser].getName())
  private val SEPARATOR: Char = ':'

  /** Read .pgpass resource
    *
    * @param hostname hostname or *
    * @param port     port or *
    * @param database database or *
    * @param user     username or *
    * @return password or null
    */
  def getPassword(
      hostname: String | Null,
      port: String | Null,
      database: String | Null,
      user: String | Null
  ): String | Null = getPassword(hostname, port, database, user, Environment.system)

  /** Not in pgjdbc: `getPassword` reading `PGPASSFILE` (and `APPDATA` on Windows) from `env`, so tests can pass
    * their own environment instead of changing the process's (see Environment for why).
    */
  def getPassword(
      hostname: String | Null,
      port: String | Null,
      database: String | Null,
      user: String | Null,
      env: Environment
  ): String | Null = {
    if (hostname == null || hostname.isEmpty()) {
      null
    } else if (port == null || port.isEmpty()) {
      null
    } else if (database == null || database.isEmpty()) {
      null
    } else if (user == null || user.isEmpty()) {
      null
    } else {
      val pgPassParser = new PgPassParser(hostname, port, database, user, env)
      pgPassParser.findPassword()
    }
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
        FileUtils.newBufferedInputStream(resourceName)
    }
  }

  // choose resource where to search for service description
  private def findPgPasswordResourceName(env: Environment): String | Null = boundary {
    // default file name
    val pgPassFileDefaultName = PGEnvironment.PGPASSFILE.getDefaultValue()

    // if there is value, use it - 1st priority
    {
      val propertyName = PGEnvironment.ORG_POSTGRESQL_PGPASSFILE.getName()
      val resourceName = System.getProperty(propertyName)
      if (resourceName != null && !resourceName.trim().isEmpty()) {
        LOGGER.log(
          Level.FINE,
          "Value [{0}] selected from property [{1}]",
          Array[AnyRef](resourceName, propertyName)
        )
        break(resourceName)
      }
    }

    // if there is value, use it - 2nd priority
    {
      val envVariableName = PGEnvironment.PGPASSFILE.getName()
      val resourceName = env.getenv(envVariableName)
      if (resourceName != null && !resourceName.trim().isEmpty()) {
        LOGGER.log(
          Level.FINE,
          "Value [{0}] selected from environment variable [{1}]",
          Array[AnyRef](resourceName, envVariableName)
        )
        break(resourceName)
      }
    }

    // if file in user home is readable, use it, otherwise continue - 3rd priority
    {
      var resourceName = ""
      if (!OSUtil.isWindows()) {
        resourceName += "."
      }
      resourceName += pgPassFileDefaultName
      if (OSUtil.isWindows()) {
        resourceName += ".conf"
      }
      val resourceFile = new File(OSUtil.getUserConfigRootDirectory(env), resourceName)
      if (resourceFile.canRead()) {
        LOGGER.log(
          Level.FINE,
          "Value [{0}] selected because file exist in user home directory",
          Array[AnyRef](resourceFile.getAbsolutePath())
        )
        break(resourceFile.getAbsolutePath())
      }
    }

    // otherwise null
    LOGGER.log(Level.FINE, "Value for resource [{0}] not found", pgPassFileDefaultName)
    null
  }

  //
  private def extractPassword(line: String): String = {
    val sb = new java.lang.StringBuilder()
    // take all characters up to separator (which is colon)
    // remove escaping colon and backslash ("\\ -> \" ; "\: -> :")
    // single backslash is not considered as error ("\a -> \a")
    boundary {
      var i = 0
      while (i < line.length()) {
        var chr = line.charAt(i)
        if (chr == '\\' && (i + 1) < line.length()) {
          val nextChr = line.charAt(i + 1)
          if (nextChr == '\\' || nextChr == SEPARATOR) {
            chr = nextChr
            i += 1
          }
        } else if (chr == SEPARATOR) {
          break()
        }
        sb.append(chr)
        i += 1
      }
    }
    sb.toString()
  }

  //
  private def checkForPattern(line: String, value: String): String | Null = boundary {
    var result: String | Null = null
    if (line.startsWith("*:")) {
      // any value match
      result = line.substring(2)
    } else {
      var lPos = 0
      // Why not to split by separator (:) and compare by elements?
      // Ipv6 makes in tricky. ipv6 may contain different number of colons. Also, to maintain compatibility with libpq.
      // Compare beginning of line and value char by char.
      // line may have escaped values, value does not have escaping
      // line escaping is not mandatory. These are considered equal: "ab\cd:ef" == "ab\\cd\:ef" == "ab\cd\:ef" == "ab\\cd:ef"
      var vPos = 0
      while (vPos < value.length()) {
        if (lPos >= line.length()) {
          break(null)
        }
        var l = line.charAt(lPos)
        if (l == '\\') {
          if ((lPos + 1) >= line.length()) {
            break(null)
          }
          val next = line.charAt(lPos + 1)
          if (next == '\\' || next == SEPARATOR) {
            l = next
            lPos += 1
          }
        }
        lPos += 1
        val v = value.charAt(vPos)
        if (l != v) {
          break(null)
        }
        vPos += 1
      }
      if (line.charAt(lPos) == SEPARATOR) {
        result = line.substring(lPos + 1)
      }
    }
    result
  }
}
