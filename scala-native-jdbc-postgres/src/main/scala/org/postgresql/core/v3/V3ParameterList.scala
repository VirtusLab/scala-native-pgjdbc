/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.ParameterList

import java.sql.SQLException

/** Common interface for all V3 parameter list implementations.
  */
private[v3] trait V3ParameterList extends ParameterList {

  /** Ensure that all parameters in this list have been assigned values. Return
    * silently if all is well, otherwise throw an appropriate exception.
    */
  @throws[SQLException]
  def checkAllParametersSet(): Unit

  /** Convert any function output parameters to the correct type (void) and set
    * an ignorable value for it.
    */
  def convertFunctionOutParameters(): Unit

  /** Return a list of the SimpleParameterList objects that make up this
    * parameter list. If this object is already a SimpleParameterList, returns
    * null (avoids an extra array construction in the common case).
    *
    * @return
    *   an array of single-statement parameter lists, or null if this object is
    *   already a single-statement parameter list.
    */
  def getSubparams(): Array[SimpleParameterList] | Null

  /** Return the parameter type information.
    * @return
    *   an array of Oid type information
    */
  def getParamTypes(): Array[Int] | Null

  /** Return the flags for each parameter.
    * @return
    *   an array of bytes used to store flags.
    */
  def getFlags(): Array[Byte] | Null

  /** Return the encoding for each parameter.
    * @return
    *   nested byte array of bytes with encoding information.
    */
  def getEncoding(): Array[Array[Byte] | Null] | Null
}
