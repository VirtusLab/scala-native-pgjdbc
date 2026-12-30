/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.io.{InputStream, OutputStream, Reader, Writer}

trait Clob {
  def length(): Long
  def getSubString(pos: Long, length: Int): String
  def getCharacterStream(): Reader
  def getCharacterStream(pos: Long, length: Long): Reader
  def getAsciiStream(): InputStream
  def position(searchstr: String, start: Long): Long
  def position(searchstr: Clob, start: Long): Long
  def setString(pos: Long, str: String): Int
  def setString(pos: Long, str: String, offset: Int, len: Int): Int
  def setAsciiStream(pos: Long): OutputStream
  def setCharacterStream(pos: Long): Writer
  def truncate(len: Long): Unit
  def free(): Unit
}
