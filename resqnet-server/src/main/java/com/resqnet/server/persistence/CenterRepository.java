package com.resqnet.server.persistence;

import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.server.persistence.Records.CenterRecord;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class CenterRepository {

    public List<CenterDto> findAll(Connection c) throws SQLException {
        List<CenterDto> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT code, name, region, latitude, longitude, phone FROM coordination_center ORDER BY code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new CenterDto(rs.getString("code"), rs.getString("name"), rs.getString("region"),
                        new GeoPoint(rs.getDouble("latitude"), rs.getDouble("longitude")), rs.getString("phone")));
            }
        }
        return result;
    }

    public Optional<CenterRecord> findByCode(Connection c, String code) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id, code FROM coordination_center WHERE code = ?")) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new CenterRecord(rs.getInt("id"), rs.getString("code"))) : Optional.empty();
            }
        }
    }

    public Optional<CenterDto> findDtoById(Connection c, int id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT code, name, region, latitude, longitude, phone FROM coordination_center WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new CenterDto(rs.getString("code"), rs.getString("name"), rs.getString("region"),
                        new GeoPoint(rs.getDouble("latitude"), rs.getDouble("longitude")), rs.getString("phone")));
            }
        }
    }
}
