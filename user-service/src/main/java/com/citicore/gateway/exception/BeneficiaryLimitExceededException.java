package com.citicore.gateway.exception;

public class BeneficiaryLimitExceededException extends RuntimeException {

    private final String limitType;
    private final int limit;
    private final long currentCount;

    public BeneficiaryLimitExceededException(String limitType, String message, int limit, long currentCount) {
        super(message);
        this.limitType = limitType;
        this.limit = limit;
        this.currentCount = currentCount;
    }

    public String getLimitType() {
        return limitType;
    }

    public int getLimit() {
        return limit;
    }

    public long getCurrentCount() {
        return currentCount;
    }
}