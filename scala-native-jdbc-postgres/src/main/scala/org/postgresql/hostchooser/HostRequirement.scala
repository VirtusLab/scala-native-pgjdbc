/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.hostchooser

/** Describes the required server type.
  *
  * Java gives each constant its own `allowConnectingTo` body; Scala 3 enum cases cannot have bodies, so each case passes its
  * body as a constructor argument and `allowConnectingTo` delegates to it.
  */
enum HostRequirement(private val allowConnectingToImpl: (HostStatus | Null) => Boolean)
    extends java.lang.Enum[HostRequirement] {
  case any
      extends HostRequirement(status => status != HostStatus.ConnectFail)

  /** @deprecated we no longer use the terms master or slave in the driver, or the PostgreSQL
    *        project.
    */
  @deprecated("we no longer use the terms master or slave in the driver, or the PostgreSQL project")
  case master
      extends HostRequirement(status => HostRequirement.primary.allowConnectingTo(status))

  case primary
      extends HostRequirement(status => status == HostStatus.Primary || status == HostStatus.ConnectOK)

  case secondary
      extends HostRequirement(status => status == HostStatus.Secondary || status == HostStatus.ConnectOK)

  case preferSecondary
      extends HostRequirement(status => status != HostStatus.ConnectFail)

  case preferPrimary
      extends HostRequirement(status => status != HostStatus.ConnectFail)

  def allowConnectingTo(status: HostStatus | Null): Boolean = allowConnectingToImpl(status)
}

object HostRequirement {

  /** The postgreSQL project has decided not to use the term slave to refer to alternate servers.
    * secondary or standby is preferred. We have arbitrarily chosen secondary.
    * As of Jan 2018 in order not to break existing code we are going to accept both slave or
    * secondary for names of alternate servers.
    *
    * <p>The current policy is to keep accepting this silently but not document slave, or slave preferSlave</p>
    *
    * <p>As of Jul 2018 silently deprecate the use of the word master as well</p>
    *
    * @param targetServerType the value of {@code targetServerType} connection property
    * @return HostRequirement
    */
  def getTargetServerType(targetServerType: String): HostRequirement = {

    val allowSlave = targetServerType.replace("lave", "econdary").replace("master", "primary")
    // Java's Enum.valueOf (the Scala 3 enum valueOf words its message differently)
    values
      .find(_.name() == allowSlave)
      .getOrElse(
        throw new IllegalArgumentException(
          "No enum constant org.postgresql.hostchooser.HostRequirement." + allowSlave
        )
      )
  }
}
