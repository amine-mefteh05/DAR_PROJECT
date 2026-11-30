"""Container health check: performs a real CORBA call (status()) through IIOP."""
from __future__ import annotations

import os
import sys

from omniORB import CORBA

import resqnet.decision as idl


def main() -> int:
    port = int(os.environ.get("ENGINE_PORT", "1050"))
    orb = CORBA.ORB_init([sys.argv[0], "-ORBclientCallTimeOutPeriod", "3000"], CORBA.ORB_ID)
    try:
        ref = orb.string_to_object(f"corbaloc:iiop:1.2@127.0.0.1:{port}/DecisionEngine")
        engine = ref._narrow(idl.DecisionEngine)
        if engine is None:
            print("unexpected object type")
            return 1
        status = engine.status()
        print(f"{status.engineName} {status.engineVersion} up, {status.requestsServed} decisions served")
        return 0
    except CORBA.Exception as exc:
        print(f"decision engine unhealthy: {exc}")
        return 1
    finally:
        orb.destroy()


if __name__ == "__main__":
    sys.exit(main())
