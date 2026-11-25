# ADR-001: Replace the AquaClean Thing Type with `duofresh`

## Status

Accepted

## Context

The skeleton binding defined Thing type `bluetooth:geberit` labelled "Geberit AquaClean" but exposed no functionality.
The protocol source ([dwd1/geberit_toilet](https://github.com/dwd1/geberit_toilet)) only works reliably with DuoFresh modules (series 252): AquaClean data points have no metadata, and its data-point path fails on AquaClean devices (upstream issue #2).
Change `add-secure-session` (Requirement "DuoFresh Thing type and configuration") scopes the binding to DuoFresh.

## Decision

We replace `bluetooth:geberit` with `bluetooth:duofresh` (label "Geberit DuoFresh"), with configuration parameters `address`, `pin` and `pollInterval`.
No migration is provided: the old Thing type never did anything, so users recreate the Thing from the inbox.
Other Geberit families get their own Thing types in later changes if they are ever supported.

## Consequences

### Positive

- The Thing type name matches what the binding actually supports.
- Separate Thing types per family keep the static channel sets simple.

### Negative

- Existing `bluetooth:geberit` Things become orphaned and have to be deleted and rediscovered.
