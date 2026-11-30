# syntax=docker/dockerfile:1
# RESQNET decision engine - Python 3.12 + omniORBpy 4.3.5 (conda-forge).
# Build context: repository root (the IDL contract lives in /idl and is shared with Java).
#   docker build -f decision-engine/Dockerfile --target runtime -t resqnet/decision-engine .
#   docker build -f decision-engine/Dockerfile --target test .        (runs the pytest suite)

FROM mambaorg/micromamba:2.10.0 AS base
RUN micromamba install -y -n base -c conda-forge python=3.12 omniorbpy=4.3.5 \
 && micromamba clean --all --yes
# Create the work directory explicitly: the legacy builder would create it owned by root.
USER root
RUN mkdir -p /opt/engine && chown "$MAMBA_USER:$MAMBA_USER" /opt/engine
USER $MAMBA_USER
WORKDIR /opt/engine
ARG MAMBA_DOCKERFILE_ACTIVATE=1
COPY --chown=$MAMBA_USER:$MAMBA_USER idl/resqnet.idl idl/resqnet.idl
# Generate Python stubs and POA skeletons from the shared IDL contract.
RUN mkdir generated && omniidl -bpython -Cgenerated idl/resqnet.idl
COPY --chown=$MAMBA_USER:$MAMBA_USER decision-engine/resqnet_engine resqnet_engine
ENV PYTHONPATH=/opt/engine/generated:/opt/engine \
    PYTHONUNBUFFERED=1 \
    ENGINE_PORT=1050

# "runtime" is declared before "test": the legacy builder (used by Testcontainers) builds every stage
# preceding the requested target, so the test stage must come last.
FROM base AS runtime
EXPOSE 1050
HEALTHCHECK --interval=10s --timeout=6s --start-period=15s --retries=3 \
  CMD ["/usr/local/bin/_entrypoint.sh", "python", "-m", "resqnet_engine.healthcheck"]
CMD ["python", "-m", "resqnet_engine"]

FROM base AS test
RUN micromamba install -y -n base -c conda-forge pytest && micromamba clean --all --yes
COPY --chown=$MAMBA_USER:$MAMBA_USER decision-engine/tests tests
RUN python -m pytest -v tests
