package org.bdinetwork.asr.onboarding.dto;

import org.jspecify.annotations.Nullable;

/// Body of the admin `sendBack` verb: the optional decision note the requestor reads as the ask.
public record SendBackReq(@Nullable String note) {
}
