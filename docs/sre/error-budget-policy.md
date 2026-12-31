# Error Budget Policy

This policy defines how teams respond to error budget consumption across all services defined in [slos.md](slos.md).

## Burn-Rate Thresholds

| Burn Rate | Remaining Budget Trigger | Action |
| --- | --- | --- |
| **14.4x** (`5m` & `1h`) | Rapid exhaustion (~2 days to 0%) | Immediate page; halt risky deployments; initiate incident response. |
| **6x** (`30m` & `6h`) | Elevated exhaustion (~5 days to 0%) | Page on-call; investigate root cause and recent releases. |
| **3x** (`6h` & `3d`) | Slow sustained burn (~10 days to 0%) | Create prioritized reliability ticket for the next sprint. |
| **< 1x** | Healthy | Normal feature velocity. |

## Escalation & Recovery

- If a service exhausts **100%** of its 30-day error budget (see the [30-day availability query](slos.md#availability-sli)), freeze non-critical feature releases for that service until reliability work restores SLO compliance.
- Critical fixes, security patches, and rollback deployments remain exempt from the freeze.
