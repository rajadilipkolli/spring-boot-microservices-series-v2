<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:31754b304a56fa690a952df259d8b3f2e3649969b43cf90f0bfe156a1287a9f2 -->

# Dead Letter Queue (DLQ) & Retry Runbook

## 1. Retry Strategy
- **Framework**: Spring Kafka @RetryableTopic.
- **Attempts**: 3 attempts total (1 initial + 2 retries).
- **Backoff**: Exponential backoff (e.g., 1000ms, 2000ms).

## 2. DLQ Routing
- The payment order listener routes exhausted retries and excluded permanent failures from `orders` to `orders.dlt` (lowercase `.dlt`). The inventory order listener routes exhausted retries from `orders` to `orders-dlt-inventory`.
- `FAIL_ON_ERROR` is not configured by these listeners. If selected as a `DltStrategy`, it controls what happens when processing a record already on a DLT fails; it does not classify an original-record deserialization failure or choose its DLT suffix.
- Both order listeners receive strings and parse JSON inside the listener with `JsonMapper`, so malformed JSON is a listener-processing failure and follows that listener's retry/DLT path. Inventory wraps its key and value `StringDeserializer` delegates in `ErrorHandlingDeserializer`, while payment uses `StringDeserializer` directly. The wrapper handles Kafka deserializer failures before listener invocation; it does not parse or validate the JSON text. Inventory's separate `productTopic` listener has no `@RetryableTopic` DLT configuration and must not be assumed to route malformed product JSON to either order DLT.

## 3. Poison Message Handling
- Alerts trigger in Grafana when the DLT message rate > 0 for 5 minutes.
- **Action**: 
  1. Inspect the message payload and exception stack trace in the log via Loki.
  2. If the issue is a bug in the code, fix the code and deploy.
  3. If the payload is fundamentally malformed and cannot be processed, discard the message manually or log a defect for the producing system.

## 4. Replay Procedure
To replay messages from the DLQ back to the main topic:
1. Select the consumer-specific source: replay `orders.dlt` for new payment failures, `orders-dlt-payment` only for payment failures written before the cutover, or `orders-dlt-inventory` for inventory failures. Send them to the main `orders` topic. Do not combine them; preserve the original key and headers and replay one listener's failures at a time with a dedicated consumer or an approved Kafka administration tool.
2. Ensure the consumers are ready for the re-injected payload.
3. Pause the replay if the corresponding DLT grows, consumer lag does not recover, or the same exception recurs; retain offsets and evidence so replay can resume without duplicating the entire batch.

## 5. Payment Retry Topic Cutover

1. Pause all publishers to `orders`, including replays and outbox publishers, and let in-flight sends finish. Keep the old payment deployment running so it can finish the payment group's backlog on `orders` and consume its legacy retries.
2. Discover the legacy `orders-retry-payment-*` topics and their payment consumer groups. Drain the legacy topics with the old deployment. Check committed offsets against end offsets for every partition of `orders` in the payment group and every legacy retry partition in its group. Wait for in-flight processing and scheduled retries to finish; confirm offsets have caught up and end offsets stay stable across checks. Account separately for records that reached the legacy DLT.
3. If the backlog cannot drain, defer the switch until the failures are resolved or the pending records have been migrated and reconciled. The DLT replay above does not drain retry topics; it republishes to `orders` and would send the records through both payment and inventory.
4. Retire the old payment consumers only after accounting for the legacy retry records. Deploy the new payment listeners and verify subscriptions to `orders`, `orders.retry-0`, `orders.retry-1`, and `orders.dlt` before resuming publishers. Watch retry lag and DLT growth after resuming. Keep the legacy DLT available for pre-cutover failures.


<!-- /coderabbit-ai-generated:v1 -->