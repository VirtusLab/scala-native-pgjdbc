/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.sql

import java.io.{InputStream, OutputStream, Reader, Writer}

trait SQLXML {
  def free(): Unit
  def getBinaryStream(): InputStream
  def setBinaryStream(): OutputStream
  def getCharacterStream(): Reader
  def setCharacterStream(): Writer
  def getString(): String
  def setString(value: String): Unit
  def getSource[T <: javax.xml.transform.Source](sourceClass: Class[T]): T
  def setResult[T <: javax.xml.transform.Result](resultClass: Class[T]): T
}
