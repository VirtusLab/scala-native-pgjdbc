/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.scram.common.exception

/** This class represents an error when parsing SCRAM messages.
  *
  * @constructor
  *   Constructs a new instance of ScramParseException with a detailed message.
  * @param detail
  *   A String containing details about the exception
  */
@SerialVersionUID(1L)
class ScramParseException(detail: String) extends ScramException(detail) {

  /** Constructs a new instance of ScramParseException with a detailed message
    * and a root cause.
    *
    * (Scala has a single superclass constructor call per class, so the
    * two-argument Java `super(detail, ex)` is expressed as `super(detail)`
    * followed by `initCause(ex)`, which sets the same cause.)
    *
    * @param detail
    *   A String containing details about the exception
    * @param ex
    *   The root exception
    */
  def this(detail: String, ex: Throwable) = {
    this(detail)
    initCause(ex)
  }

}
