/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.net

import java.io.{BufferedInputStream, ByteArrayOutputStream, FileInputStream, IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Minimal `java.net.URL` for Scala Native, whose javalib has no `URL` class.
  *
  * pgjdbc uses `new URL(resourceName).openStream()` to read configuration resources
  * (`jdbcurlresolver.PgPassParser`, `PgServiceConfParser`) and falls back to a plain file when the
  * constructor throws `MalformedURLException`. This shim parses a spec the way the JDK's
  * `URL(String)` constructor does: the protocol is the prefix before the first `:` when it occurs
  * before any `/` and is a valid scheme name, otherwise `MalformedURLException("no protocol: ...")`;
  * a scheme without a JDK handler gives `MalformedURLException("unknown protocol: ...")`.
  *
  * `openStream()` reads `file:` URLs (local host only), like the JDK file handler. Other protocols
  * parse but have no stream support on Scala Native: `openStream()` throws an `IOException`.
  */
final class URL private (parts: URL.Parts) {
  private val protocol: String = parts.protocol
  private val host: String = parts.host
  private val port: Int = parts.port
  private val authority: String | Null = parts.authority
  private val path: String = parts.path
  private val query: String | Null = parts.query
  private val ref: String | Null = parts.ref

  @throws[MalformedURLException]
  def this(spec: String) = this(URL.parse(spec))

  def getProtocol(): String = protocol
  def getHost(): String = host
  def getPort(): Int = port
  def getDefaultPort(): Int = URL.defaultPort(protocol)
  def getAuthority(): String | Null = authority
  def getPath(): String = path
  def getQuery(): String | Null = query
  def getFile(): String = if (query == null) path else path + "?" + query
  def getRef(): String | Null = ref

  @throws[IOException]
  def openStream(): InputStream = {
    if (protocol == "file") {
      if (host.isEmpty || host == "~" || host.equalsIgnoreCase("localhost")) {
        new BufferedInputStream(new FileInputStream(URL.decode(path)))
      } else {
        throw new IOException("remote file URLs are not supported on Scala Native: " + toExternalForm())
      }
    } else {
      throw new IOException("protocol " + protocol + " is not supported on Scala Native: " + toExternalForm())
    }
  }

  def toExternalForm(): String = {
    val sb = new java.lang.StringBuilder()
    sb.append(protocol).append(':')
    if (authority != null) {
      sb.append("//").append(authority)
    }
    sb.append(path)
    if (query != null) sb.append('?').append(query)
    if (ref != null) sb.append('#').append(ref)
    sb.toString
  }

  override def toString(): String = toExternalForm()

  override def equals(obj: Any): Boolean = obj match {
    case u: URL => toExternalForm() == u.toExternalForm()
    case _      => false
  }

  override def hashCode(): Int = toExternalForm().hashCode
}

object URL {
  private[net] final case class Parts(
      protocol: String,
      host: String,
      port: Int,
      authority: String | Null,
      path: String,
      query: String | Null,
      ref: String | Null
  )

  private val knownProtocols = Set("file", "jar", "http", "https", "ftp", "mailto", "jrt")

  private def defaultPort(protocol: String): Int = protocol match {
    case "http"  => 80
    case "https" => 443
    case "ftp"   => 21
    case _       => -1
  }

  private def isValidProtocol(p: String): Boolean = {
    if (p.isEmpty || !Character.isLetter(p.charAt(0))) false
    else {
      var i = 1
      var ok = true
      while (ok && i < p.length) {
        val c = p.charAt(i)
        ok = Character.isLetterOrDigit(c) || c == '.' || c == '+' || c == '-'
        i += 1
      }
      ok
    }
  }

  @throws[MalformedURLException]
  private[net] def parse(original: String): Parts = {
    if (original == null) throw new MalformedURLException("no protocol: null")
    var limit = original.length
    while (limit > 0 && original.charAt(limit - 1) <= ' ') limit -= 1
    var start = 0
    while (start < limit && original.charAt(start) <= ' ') start += 1
    if (original.regionMatches(true, start, "url:", 0, 4)) start += 4

    var protocol: String | Null = null
    if (start < original.length && original.charAt(start) != '#') {
      var i = start
      var done = false
      while (!done && i < limit) {
        val c = original.charAt(i)
        if (c == '/') done = true
        else if (c == ':') {
          val s = original.substring(start, i).toLowerCase(Locale.ROOT)
          if (isValidProtocol(s)) {
            protocol = s
            start = i + 1
          }
          done = true
        }
        i += 1
      }
    }
    if (protocol == null) throw new MalformedURLException("no protocol: " + original)
    val proto: String = protocol.nn
    if (!knownProtocols.contains(proto)) throw new MalformedURLException("unknown protocol: " + proto)

    var rest = original.substring(start, limit)
    var ref: String | Null = null
    val hashIdx = rest.indexOf('#')
    if (hashIdx >= 0) {
      ref = rest.substring(hashIdx + 1)
      rest = rest.substring(0, hashIdx)
    }
    var query: String | Null = null
    val qIdx = rest.indexOf('?')
    if (qIdx >= 0) {
      query = rest.substring(qIdx + 1)
      rest = rest.substring(0, qIdx)
    }
    var authority: String | Null = null
    var host = ""
    var port = -1
    var path = rest
    if (rest.startsWith("//")) {
      val slash = rest.indexOf('/', 2)
      val auth = if (slash < 0) rest.substring(2) else rest.substring(2, slash)
      path = if (slash < 0) "" else rest.substring(slash)
      authority = auth
      val at = auth.lastIndexOf('@')
      // JDK URLStreamHandler.parseURL: more than one '@' leaves the host empty
      val hostPort =
        if (at >= 0 && auth.indexOf('@') != at) ""
        else if (at >= 0) auth.substring(at + 1)
        else auth
      val colon =
        if (hostPort.startsWith("[")) {
          val close = hostPort.indexOf(']')
          if (close < 0) throw new MalformedURLException("Invalid host: " + hostPort)
          hostPort.indexOf(':', close)
        } else hostPort.indexOf(':')
      if (colon >= 0) {
        host = hostPort.substring(0, colon)
        val portStr = hostPort.substring(colon + 1)
        if (portStr.nonEmpty) {
          try {
            port = Integer.parseInt(portStr)
          } catch {
            case _: NumberFormatException =>
              throw new MalformedURLException("Invalid port number :" + portStr)
          }
          if (port < -1) throw new MalformedURLException("Invalid port number :" + port)
        }
      } else {
        host = hostPort
      }
    }
    Parts(proto, host, port, authority, path, query, ref)
  }

  /** Percent-decodes a URL path as UTF-8 (like the JDK's `ParseUtil.decode`; `+` stays `+`). */
  private def decode(s: String): String = {
    if (s.indexOf('%') < 0) s
    else {
      val out = new ByteArrayOutputStream()
      var i = 0
      while (i < s.length) {
        val c = s.charAt(i)
        if (c == '%') {
          // JDK ParseUtil.decode: a truncated or non-hex escape is an IllegalArgumentException
          if (i + 2 >= s.length)
            throw new IllegalArgumentException("Malformed escape pair at index " + i + ": " + s)
          val hex = s.substring(i + 1, i + 3)
          val b =
            try Integer.parseInt(hex, 16)
            catch {
              case _: NumberFormatException =>
                throw new IllegalArgumentException("Malformed escape pair at index " + i + ": " + s)
            }
          out.write(b)
          i += 3
        } else {
          var j = i
          while (j < s.length && s.charAt(j) != '%') j += 1
          if (j == i) j = i + 1
          val bytes = s.substring(i, j).getBytes(StandardCharsets.UTF_8)
          out.write(bytes, 0, bytes.length)
          i = j
        }
      }
      try {
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
          .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
          .decode(java.nio.ByteBuffer.wrap(out.toByteArray))
          .toString
      } catch {
        case _: java.nio.charset.CharacterCodingException =>
          throw new IllegalArgumentException("Error decoding percent encoded characters")
      }
    }
  }
}
