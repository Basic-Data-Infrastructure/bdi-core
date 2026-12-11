# TDR Template

*Copy this template for new Technical Decision Records. TDRs are low-level, builder-facing decisions; see
[../../../../../docs/ai/adrs/README.md](../../../../../docs/ai/adrs/README.md) for when to use a TDR rather than an [ADR](../../../../../docs/arc42/09-decisions/README.md).*

```yaml
---
owner: "CORE | MARKETPLACE | <ASSOCIATION>"
status: Proposed
lastUpdate: YYYY-MM-DD
---
```

# TDR-[OWNER]-[NNNN]: [Decision Title]

*Date: YYYY-MM-DD*  
*Status: [Proposed | Accepted | Reviewed | Approved | Rejected | Superseded by TDR-OWNER-NNNN]*<br>
*Deciders: [List of people involved in the decision]*

## Context and Problem Statement

[The technical problem to be addressed. Include the constraints and the builder-level context a future reader of the
code would need.]

## Considered Options

### Option 1: [Option Name]
- **Description**: [Brief description]
- **Pros**: [List advantages]
- **Cons**: [List disadvantages]

### Option 2: [Option Name]
- **Description**: [Brief description]
- **Pros**: [List advantages]
- **Cons**: [List disadvantages]

## Decision Outcome

**Chosen option**: [Selected option and brief rationale]

### Rationale
[Why this option was selected — technical considerations, risk, cost/benefit.]

### Consequences
- **Positive**: [Expected benefits]
- **Negative**: [Expected drawbacks or risks]
- **Neutral**: [Other implications]

## Implementation Plan

1. **Phase 1**: [First implementation steps]
2. **Phase 2**: [Follow-up actions]
3. **Phase 3**: [Future considerations]

## Related Documents

- [Link to related ADRs / TDRs]
- [Link to relevant architecture documentation]

## Status History

| Date | Status | Notes |
|------|--------|-------|
| YYYY-MM-DD | Proposed | Initial proposal |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-OWNER-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
