/*
 * Copyright (c) 2014, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.hostchooser

enum HostRequirement extends java.lang.Enum[HostRequirement] {
  case any, master, primary, secondary, preferSecondary, preferPrimary

  def allowConnectingTo(status: HostStatus | Null): Boolean = this match {
    case HostRequirement.any    => status != HostStatus.ConnectFail
    case HostRequirement.master =>
      HostRequirement.primary.allowConnectingTo(status)
    case HostRequirement.primary =>
      status == HostStatus.Primary || status == HostStatus.ConnectOK
    case HostRequirement.secondary =>
      status == HostStatus.Secondary || status == HostStatus.ConnectOK
    case HostRequirement.preferSecondary => status != HostStatus.ConnectFail
    case HostRequirement.preferPrimary   => status != HostStatus.ConnectFail
  }
}

object HostRequirement {
  def getTargetServerType(targetServerType: String): HostRequirement = {
    val allowSlave =
      targetServerType.replace("lave", "econdary").replace("master", "primary")
    HostRequirement.valueOf(allowSlave)
  }
}
