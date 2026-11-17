# TODO

Open follow-ups that are not tracked as re-scale issues. Remove an entry when it is done.

## Found during Slice 5 (2026-11-17)

- [ ] **Flaky `ConnectionTests.pGStreamSettings` on macOS 27.2: kernel race, not a port bug.** About 1 in 50 runs,
      the copied `PGStream`'s `getReceiveBufferSize()` returns 263360 instead of 2048. Root cause (2026-11-17), reproduced with
      plain Python sockets, independent of Scala Native and of the driver: on macOS 27.2 a TCP socket's `SO_RCVBUF` set right
      after `connect()` is overwritten asynchronously by receive-buffer auto-tuning (`net.inet.tcp.doautorcvbuf=1`) within
      about 20 ms, to 263360. That happened to 70-80% of loopback connections, with blocking and non-blocking connects, against
      PostgreSQL behind Colima and against a plain local listener alike. A value set again after that sticks, and a socket that
      has already carried traffic keeps it (the old stream reads 2048 every time). The test reads the value back microseconds
      after pgjdbc's `PGStream(PGStream, int)` sets it, so it only loses the race occasionally (35/2000 in the same sequence in
      Python). Our port matches pgjdbc line by line, and pgjdbc on the JVM issues the same syscalls, so it is exposed the same
      way. Open: decide whether to leave it (pgjdbc behaviour), report it to Apple, or confirm with
      `sudo sysctl net.inet.tcp.doautorcvbuf=0` that disabling auto-tuning removes it. Probes:
      `rcvloop.py`/`rcvloop2.py`/`rcvloop3.py` in the session scratchpad (not kept).
