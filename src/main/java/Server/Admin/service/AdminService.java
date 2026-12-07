package Server.Admin.service;

import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 모든 쓰기 작업의 트랜잭션 경계를 담당한다.
 * Controller에서 예외를 응답으로 변환하기 전에 이 Service 프록시를 빠져나오므로,
 * DB 예외가 발생하면 Spring이 트랜잭션을 롤백할 수 있다.
 */
@Service
public class AdminService {

    private static final List<String> INCIDENT_TYPES = List.of(
            "네트워크 오류", "전원 오류", "시스템 오류"
    );
    private static final Pattern ROOM_NUMBER_PATTERN = Pattern.compile("^(\\d+)호");

    private final JdbcTemplate jdbcTemplate;

    public AdminService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void registerServer(String rackId, String name, String ipAddress) {
        // SERVER_ID는 Oracle IDENTITY가 발급한다.
        // 랙 용량 확인/사용량 증감/이력은 DB 트리거가 처리한다.
        jdbcTemplate.execute(
                "{call SP_MANAGE_SERVER(?, ?, ?, ?, ?)}",
                (CallableStatementCallback<Void>) cs -> {
                    cs.setString(1, "REGISTER");
                    cs.setNull(2, Types.NUMERIC); // REGISTER에서는 IDENTITY가 SERVER_ID 발급
                    cs.setString(3, rackId);
                    cs.setString(4, name);
                    cs.setString(5, ipAddress);
                    cs.execute();
                    return null;
                }
        );
    }

    @Transactional
    public void moveServer(int serverId, String targetRackId) {
        jdbcTemplate.execute(
                "{call SP_MANAGE_SERVER(?, ?, ?, ?, ?)}",
                (CallableStatementCallback<Void>) cs -> {
                    cs.setString(1, "MOVE");
                    cs.setInt(2, serverId);
                    cs.setString(3, targetRackId);
                    cs.setNull(4, Types.VARCHAR); // MOVE에서는 사용하지 않는 이름
                    cs.setNull(5, Types.VARCHAR); // MOVE에서는 사용하지 않는 IP
                    cs.execute();
                    return null;
                }
        );
    }

    @Transactional
    public void assignIncident(int incidentId, int employeeId) {
        jdbcTemplate.execute(
                "{call SP_ASSIGN_INCIDENT(?, ?)}",
                (CallableStatementCallback<Void>) cs -> {
                    cs.setInt(1, incidentId);
                    cs.setInt(2, employeeId);
                    cs.execute();
                    return null;
                }
        );
    }

    @Transactional
    public void completeRepair(int incidentId, int employeeId, String actionNote) {
        jdbcTemplate.execute(
                "{call SP_COMPLETE_REPAIR(?, ?, ?)}",
                (CallableStatementCallback<Void>) cs -> {
                    cs.setInt(1, incidentId);
                    cs.setInt(2, employeeId);
                    cs.setString(3, actionNote);
                    cs.execute();
                    return null;
                }
        );
    }

    @Transactional
    public String addRack(int roomId, int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("랙 수용량은 1 이상이어야 합니다.");
        }

        // 동일 서버실에 대한 동시 랙 추가를 직렬화한다.
        String roomName = jdbcTemplate.queryForObject(
                "SELECT ROOM_NAME FROM SERVER_ROOM WHERE ROOM_ID = ? FOR UPDATE",
                String.class,
                roomId
        );

        Matcher matcher = ROOM_NUMBER_PATTERN.matcher(roomName.trim());
        if (!matcher.find()) {
            throw new IllegalArgumentException("서버실 이름에서 호수를 확인할 수 없습니다.");
        }

        String roomNumber = matcher.group(1);
        List<String> existingRacks = jdbcTemplate.queryForList(
                "SELECT RACK_ID FROM RACK WHERE ROOM_ID = ?",
                String.class,
                roomId
        );

        String newRackId = null;
        String rackLetter = null;
        for (char letter = 'A'; letter <= 'Z'; letter++) {
            String candidate = roomNumber + "-" + letter;
            if (!existingRacks.contains(candidate)) {
                newRackId = candidate;
                rackLetter = String.valueOf(letter);
                break;
            }
        }

        if (newRackId == null) {
            throw new IllegalArgumentException("해당 서버실은 랙을 더 추가할 수 없습니다.");
        }

        jdbcTemplate.update(
                "INSERT INTO RACK (RACK_ID, ROOM_ID, RACK_NAME, CAPACITY) VALUES (?, ?, ?, ?)",
                newRackId,
                roomId,
                "RACK-" + rackLetter,
                capacity
        );
        return newRackId;
    }

    @Transactional
    public Map<String, String> triggerRandomIncident(String requestedType) {
        String finalType = (requestedType == null || requestedType.isBlank() ||
                "랜덤 선택".equals(requestedType))
                ? INCIDENT_TYPES.get(ThreadLocalRandom.current().nextInt(INCIDENT_TYPES.size()))
                : requestedType;

        if (!INCIDENT_TYPES.contains(finalType)) {
            throw new IllegalArgumentException("지원하지 않는 장애 유형입니다.");
        }

        List<Map<String, Object>> normalServers = jdbcTemplate.queryForList(
                "SELECT SERVER_ID, NAME FROM SERVER WHERE STATUS = 'NORMAL'"
        );
        if (normalServers.isEmpty()) {
            throw new IllegalStateException("장애를 발생시킬 정상 서버가 없습니다.");
        }

        Map<String, Object> target = normalServers.get(
                ThreadLocalRandom.current().nextInt(normalServers.size())
        );
        int serverId = ((Number) target.get("SERVER_ID")).intValue();
        String serverName = String.valueOf(target.get("NAME"));

        // INSERT 한 번으로 TR_INCIDENT_CREATE가 서버 ERROR 및 INCIDENT 내 경보 ACTIVE를 처리한다.
        jdbcTemplate.update(
                "INSERT INTO INCIDENT (SERVER_ID, TYPE, STATUS) VALUES (?, ?, 'OPEN')",
                serverId,
                finalType
        );

        return Map.of("serverName", serverName, "incidentType", finalType);
    }

    @Transactional
    public void addEmployee(String name) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM EMPLOYEE WHERE NAME = ?",
                Integer.class,
                name
        );
        if (count != null && count > 0) {
            throw new IllegalArgumentException("이미 등록된 이름입니다.");
        }
        jdbcTemplate.update("INSERT INTO EMPLOYEE (NAME) VALUES (?)", name);
    }
}
