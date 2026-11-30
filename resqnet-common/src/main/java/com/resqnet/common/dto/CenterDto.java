package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import java.io.Serializable;
import java.util.Objects;

/** A coordination center (regional emergency operations room). */
public record CenterDto(String code, String name, String region, GeoPoint location, String phone)
        implements Serializable {

    public CenterDto {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(location, "location");
    }
}
