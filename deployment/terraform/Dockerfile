# ---------------------------------------------------------------------------
# Dockerfile — Terraform Keycloak realm runner
#
# Copies the terraform/keycloak module into the image.
# Runs as a non-root user (UID 65532) to satisfy the Kubernetes Pod Security
# `restricted` standard (runAsNonRoot: true).
#
# Build context: repo root (or deployment/)
#   docker build -f deployment/terraform/Dockerfile deployment/terraform/
# ---------------------------------------------------------------------------
FROM hashicorp/terraform:1.17

# Install tools for readiness checks and write-only password provisioning.
# The hashicorp/terraform image is Alpine-based.
RUN apk add --no-cache curl jq wget

# Fetch the locked provider when building the image. Keep the mirror outside
# /terraform so the Compose module bind mount does not hide it.
WORKDIR /terraform
COPY keycloak/versions.tf keycloak/.terraform.lock.hcl ./
RUN terraform providers mirror /opt/terraform-providers
COPY terraform.rc /etc/terraform.rc
ENV TF_CLI_CONFIG_FILE=/etc/terraform.rc

# Copy the Terraform module.
COPY keycloak/ /terraform/

# Copy the entrypoint script.
COPY entrypoint.sh /entrypoint.sh
COPY provision-keycloak-users.sh /provision-keycloak-users.sh
RUN chmod +x /entrypoint.sh /provision-keycloak-users.sh

# Create a writable .terraform directory inside the module directory.
# The Kubernetes Job mounts an emptyDir at /terraform/.terraform so Terraform
# can write provider binaries and state-backend metadata at runtime.
# Pre-creating the directory here allows the mount to work on a read-only root.
RUN mkdir -p /terraform/.terraform

# Switch to a non-root user.
# UID 65532 matches the distroless `nonroot` convention used across this repo.
USER 65532:65532

ENTRYPOINT ["/entrypoint.sh"]
