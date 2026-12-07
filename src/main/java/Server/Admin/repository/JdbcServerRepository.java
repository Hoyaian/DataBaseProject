package Server.Admin.repository;

import Server.Admin.domain.Server;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcServerRepository implements ServerRepository {

    private final JdbcTemplate jdbcTemplate;

    // 스프링이 JdbcTemplate을 자동으로 주입(DI)해 줍니다.
    public JdbcServerRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Server save(Server server) {
        // 신규 서버 등록 쿼리 (오라클 DB 테이블 컬럼과 매칭)
        String sql = "INSERT INTO SERVER (SERVER_ID, RACK_ID, NAME, IP_ADDRESS, STATUS) VALUES (?, ?, ?, ?, ?)";
        jdbcTemplate.update(sql, server.getServerId(), server.getRackId(), server.getName(), server.getIpAddress(), server.getStatus());
        return server;
    }

    @Override
    public Optional<Server> findById(Long serverId) {
        String sql = "SELECT * FROM SERVER WHERE SERVER_ID = ?";
        List<Server> result = jdbcTemplate.query(sql, serverRowMapper(), serverId);
        return result.stream().findFirst();
    }

    @Override
    public Optional<Server> findByIpAddress(String ipAddress) {
        String sql = "SELECT * FROM SERVER WHERE IP_ADDRESS = ?";
        List<Server> result = jdbcTemplate.query(sql, serverRowMapper(), ipAddress);
        return result.stream().findFirst();
    }

    @Override
    public List<Server> findAll() {
        String sql = "SELECT * FROM SERVER";
        return jdbcTemplate.query(sql, serverRowMapper());
    }

    // 데이터베이스 결과를 Server 객체로 맵핑해주는 RowMapper
    private RowMapper<Server> serverRowMapper() {
        return (rs, rowNum) -> {
            Server server = new Server();
            server.setServerId(rs.getLong("SERVER_ID"));
            server.setRackId(rs.getString("RACK_ID"));
            server.setName(rs.getString("NAME"));
            server.setIpAddress(rs.getString("IP_ADDRESS"));
            server.setStatus(rs.getString("STATUS"));

            Timestamp createdAt = rs.getTimestamp("CREATED_AT");
            if (createdAt != null) {
                server.setCreatedAt(createdAt.toLocalDateTime());
            }
            return server;
        };
    }
}