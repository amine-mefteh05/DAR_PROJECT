"""Decision engine CORBA server (omniORBpy).

The servant is activated in omniORB's INS POA under a fixed object key, so Java
clients reach it with a standard Interoperable Naming Service URL:

    corbaloc:iiop:1.2@<host>:<port>/DecisionEngine

Using corbaloc instead of a published IOR avoids embedding container-internal IP
addresses in object references, which keeps the engine reachable both from other
containers and from the host through Docker port mapping.
"""
from __future__ import annotations

import logging
import os
import signal
import sys
import threading

from omniORB import CORBA

from .servant import DecisionEngineServant

OBJECT_KEY = "DecisionEngine"
log = logging.getLogger("resqnet.engine")


def configure_logging() -> None:
    logging.basicConfig(
        level=os.environ.get("ENGINE_LOG_LEVEL", "INFO").upper(),
        format="%(asctime)s %(levelname)-5s [%(threadName)s] %(name)s - %(message)s",
        stream=sys.stdout,
    )


def start(port: int, extra_orb_args: list[str] | None = None):
    """Initialises the ORB and activates the servant. Returns (orb, servant)."""
    orb_args = [sys.argv[0] or "resqnet-engine", "-ORBendPoint", f"giop:tcp::{port}"]
    orb_args += extra_orb_args or []
    orb = CORBA.ORB_init(orb_args, CORBA.ORB_ID)
    ins_poa = orb.resolve_initial_references("omniINSPOA")
    servant = DecisionEngineServant()
    ins_poa.activate_object_with_id(OBJECT_KEY.encode("ascii"), servant)
    ins_poa._get_the_POAManager().activate()
    return orb, servant


def main() -> int:
    configure_logging()
    port = int(os.environ.get("ENGINE_PORT", "1050"))
    orb, _ = start(port)
    log.info("Decision engine ready on corbaloc:iiop:1.2@0.0.0.0:%d/%s", port, OBJECT_KEY)

    # omniORB dispatches requests on its own threads; the main thread only waits for a
    # termination signal so that Docker's SIGTERM triggers a clean ORB shutdown.
    stop = threading.Event()
    for sig in (signal.SIGTERM, signal.SIGINT):
        signal.signal(sig, lambda *_: stop.set())
    while not stop.wait(1.0):
        pass
    log.info("Shutting down decision engine")
    orb.shutdown(True)
    orb.destroy()
    return 0
