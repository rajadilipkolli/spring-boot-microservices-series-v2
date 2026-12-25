# HA Storage and Migration Boundaries

This document summarizes the storage, high-availability, and migration boundaries between local/CI deployments and hardened staging/production environments (deployed via the CircleCI workflow for `prod`).

## Kafka (Strimzi KRaft)
- **Local / CI (`base/kafka.yaml`)**: Uses a single-node StatefulSet with a persistent volume claim (`PVC`) for local development and CI durability.
- **Staging / Production (`overlays/prod/kafka-ha.yaml`)**:
  - 3 persistent `dual-role` (controller + broker) Strimzi nodes in `KafkaNodePool` (`deleteClaim: false`, `50Gi` JBOD PVC each).
  - Distributed across failure domains via `topologySpreadConstraints` (`topology.kubernetes.io/zone` and `kubernetes.io/hostname`).
  - Durability: `default.replication.factor: 3`, `min.insync.replicas: 2`, `offsets.topic.replication.factor: 3`, `transaction.state.log.replication.factor: 3`, `transaction.state.log.min.isr: 2`.
  - Security: internal TLS listener (`port: 9093`, `authentication.type: tls`), `authorization.type: simple`, `auto.create.topics.enable: false`, `unclean.leader.election.enable: false`.
  - Service alias: `kafka` (`ExternalName`) -> `kafka-kafka-bootstrap.retailstore.svc.cluster.local`.

## PostgreSQL (CloudNativePG)
- **Cluster Topology**: 3 instances (1 primary + 2 streaming standbys) reconciled with `ADR-003`:
  - `minSyncReplicas: 1`, `maxSyncReplicas: 1` (ensures zero committed transaction loss on primary failover without stalling writes when a single standby is down).
- **Storage & Backup**: `5Gi` dedicated PVC per instance with Barman S3 WAL archiving (`s3-credentials` via Vault-backed ESO) and 30-day retention.
- **Service Alias**: `postgresql` (`ExternalName`) -> `postgresql-ha-rw.retailstore.svc.cluster.local`.

## Keycloak & Terraform
- **Replicas**: 3 replicas backed by CNPG with Infinispan distributed cache (`KC_CACHE: ispn`, `KC_CACHE_STACK: kubernetes`).
- **Discovery**: Headless `keycloak-discovery` Service (`publishNotReadyAddresses: true`, port `7800`) queried by JGroups DNS ping.
- **TLS & Issuer**: Stable HTTPS issuer (`https://keycloak.local/realms/retailstore`), internal TLS cert mounted from `keycloak-internal-tls`, management health endpoint kept on HTTP for probes.
- **Provisioning**: Repeatable Terraform runner Job (`keycloak-terraform-runner`) with state isolated to `tfstate-default-keycloak-realm`.
