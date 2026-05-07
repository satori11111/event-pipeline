package com.example.eventapi.event;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.events")
public class EventsProperties {

    @Min(1)
    private int defaultPageSize = 20;

    @Min(1)
    private int maxPageSize = 100;

    @NotNull
    private String topic = "events";

    public int getDefaultPageSize() { return defaultPageSize; }
    public void setDefaultPageSize(int defaultPageSize) { this.defaultPageSize = defaultPageSize; }

    public int getMaxPageSize() { return maxPageSize; }
    public void setMaxPageSize(int maxPageSize) { this.maxPageSize = maxPageSize; }

    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }
}
