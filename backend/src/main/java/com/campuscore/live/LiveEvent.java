package com.campuscore.live;

import java.util.Map;

/** Pushed to a user's open tabs once the transaction that caused it has committed. */
public record LiveEvent(long userId, Map<String, Object> payload) {}
