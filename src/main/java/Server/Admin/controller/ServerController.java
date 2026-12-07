package Server.Admin.controller;

import Server.Admin.domain.Server;
import Server.Admin.repository.ServerRepository;
import Server.Admin.service.AdminService;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.*;

@Controller
public class ServerController {

    private final ServerRepository serverRepository;
    private final JdbcTemplate jdbcTemplate;
    private final AdminService adminService;

    public ServerController(ServerRepository serverRepository,
                            JdbcTemplate jdbcTemplate,
                            AdminService adminService) {
        this.serverRepository = serverRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.adminService = adminService;
    }

    // =====================================================
    // 1. 페이지 이동
    // =====================================================

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/servers")
    public String checkDatabase(Model model) {
        try {
            List<Server> serverList = serverRepository.findAll();
            model.addAttribute("servers", serverList);
            model.addAttribute("status", "SUCCESS");
        } catch (Exception e) {
            model.addAttribute("status", "ERROR");
            model.addAttribute("errorMessage", e.getMessage());
        }
        return "servers";
    }

    @GetMapping({"/admin", "/admin/index.html"})
    public String adminPage() {
        return "admin/index";
    }

    @GetMapping({"/engineer", "/engineer/index.html"})
    public String engineerPage() {
        return "engineer/index";
    }


    // =====================================================
    // 2. 수리 완료 이력 조회
    // =====================================================

    private List<Map<String, Object>> getResolvedHistory() {

        String sql =
                "SELECT I.INCIDENT_ID, " +
                        "       S.NAME AS SERVER_NAME, " +
                        "       I.TYPE, " +
                        "       E.NAME AS ASSIGNEE_NAME, " +
                        "       NVL(A.ACTION_NOTE, '-') AS ACTION_NOTE, " +
                        "       TO_CHAR(I.RESOLVED_AT, " +
                        "               'YYYY-MM-DD HH24:MI:SS') AS RESOLVED_AT, " +
                        "       I.STATUS " +
                        "FROM INCIDENT I " +
                        "JOIN SERVER S ON I.SERVER_ID = S.SERVER_ID " +
                        "LEFT JOIN EMPLOYEE E " +
                        "       ON I.ASSIGNEE_ID = E.EMPLOYEE_ID " +
                        "LEFT JOIN INCIDENT_ACTION A " +
                        "       ON I.INCIDENT_ID = A.INCIDENT_ID " +
                        "      AND A.ACTION_TYPE = 'REPAIR_COMPLETE' " +
                        "WHERE I.STATUS = 'RESOLVED' " +
                        "ORDER BY I.RESOLVED_AT DESC, I.INCIDENT_ID DESC";

        return jdbcTemplate.queryForList(sql);
    }


    // =====================================================
    // 3. 관리자 대시보드
    // =====================================================

    @GetMapping("/api/admin/dashboard")
    @ResponseBody
    public ResponseEntity<?> getAdminDashboard() {

        Map<String, Object> result = new HashMap<>();

        List<Server> serverEntities = serverRepository.findAll();

        List<Map<String, Object>> servers = new ArrayList<>();

        long normalServers = 0;
        long errorServers = 0;

        for (Server s : serverEntities) {

            Map<String, Object> map = new HashMap<>();

            map.put("SERVER_ID", s.getServerId());
            map.put("RACK_ID", s.getRackId());
            map.put("NAME", s.getName());
            map.put("IP_ADDRESS", s.getIpAddress());
            map.put("STATUS", s.getStatus());

            servers.add(map);

            if ("NORMAL".equals(s.getStatus())) {
                normalServers++;
            } else if ("ERROR".equals(s.getStatus())) {
                errorServers++;
            }
        }

        // 랙 현황 (VW_RACK_STATUS: 기존 조회 컬럼명 유지)
        List<Map<String, Object>> racks = jdbcTemplate.queryForList(
                "SELECT 방아이디 AS ROOM_ID, " +
                        "       서버실 AS ROOM_NAME, " +
                        "       랙코드 AS RACK_ID, " +
                        "       랙이름 AS RACK_NAME, " +
                        "       사용칸수 AS USED_COUNT, " +
                        "       최대수용량 AS CAPACITY, " +
                        "       잔여칸수 AS FREE_COUNT, " +
                        "       가동률_퍼센트 AS USAGE_RATE, " +
                        "       수용상태 AS STATUS " +
                        "FROM VW_RACK_STATUS " +
                        "ORDER BY 방아이디, 랙코드"
        );

        // 서버실 목록
        List<Map<String, Object>> rooms = jdbcTemplate.queryForList(
                "SELECT ROOM_ID, ROOM_NAME " +
                        "FROM SERVER_ROOM " +
                        "ORDER BY ROOM_NAME"
        );

        // 진행 중인 장애 (경보 상태는 INCIDENT.ALERT_STATUS를 뷰에서 제공)
        List<Map<String, Object>> incidents = jdbcTemplate.queryForList(
                "SELECT 장애번호 AS INCIDENT_ID, " +
                        "       발생서버실 AS ROOM_NAME, " +
                        "       발생랙 AS RACK_ID, " +
                        "       서버아이디 AS SERVER_ID, " +
                        "       장애장비명 AS SERVER_NAME, " +
                        "       장애유형 AS TYPE, " +
                        "       처리상태 AS STATUS, " +
                        "       담당직원 AS ASSIGNEE_NAME, " +
                        "       경과시간_분 AS ELAPSED_MIN " +
                        "FROM VW_ACTIVE_INCIDENTS " +
                        "ORDER BY 장애번호 DESC"
        );

        // 수리 완료 이력
        List<Map<String, Object>> resolvedHistory =
                getResolvedHistory();

        Map<String, Object> summary = new HashMap<>();

        summary.put("totalServers", serverEntities.size());
        summary.put("normalServers", normalServers);
        summary.put("errorServers", errorServers);
        summary.put("totalRacks", racks.size());

        result.put("summary", summary);
        result.put("servers", servers);
        result.put("racks", racks);
        result.put("rooms", rooms);
        result.put("incidents", incidents);
        result.put("resolvedHistory", resolvedHistory);

        return ResponseEntity.ok(result);
    }


    // =====================================================
    // 4. 신규 서버 등록
    // =====================================================

    @PostMapping("/api/admin/servers")
    @ResponseBody
    public ResponseEntity<?> registerServer(@RequestBody Map<String, Object> payload) {
        try {
            String name = String.valueOf(payload.getOrDefault("name", "")).trim();
            String ipAddress = String.valueOf(payload.getOrDefault("ipAddress", "")).trim();
            String rackId = String.valueOf(payload.getOrDefault("rackId", "")).trim();

            if (name.isEmpty() || ipAddress.isEmpty() || rackId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "서버 이름, IP 주소, 랙을 모두 입력해주세요."
                ));
            }

            // 용량 확인과 SERVER INSERT는 DB 트리거/프로시저 안에서 원자적으로 처리
            adminService.registerServer(rackId, name, ipAddress);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "서버 [" + name + "]가 등록되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }


    // =====================================================
    // 5. 서버 랙 이동
    // =====================================================

    @PostMapping("/api/admin/servers/move")
    @ResponseBody
    public ResponseEntity<?> moveServer(@RequestBody Map<String, Object> payload) {
        try {
            int serverId = Integer.parseInt(String.valueOf(payload.get("serverId")));
            String targetRackId = String.valueOf(payload.get("targetRackId")).trim();
            if (targetRackId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "이동할 대상 랙을 선택해주세요."
                ));
            }

            // 대상 랙 용량 검사, 두 랙 잠금, 카운트 변경은 SP_MANAGE_SERVER가 처리
            adminService.moveServer(serverId, targetRackId);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "서버가 [" + targetRackId + "] 랙으로 이동되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }


    // =====================================================
    // 6. 신규 랙 추가
    // =====================================================

    @PostMapping("/api/admin/racks")
    @ResponseBody
    public ResponseEntity<?> addRack(@RequestBody Map<String, Object> payload) {
        try {
            int roomId = Integer.parseInt(String.valueOf(payload.get("roomId")));
            int capacity = Integer.parseInt(String.valueOf(payload.get("capacity")));
            String newRackId = adminService.addRack(roomId, capacity);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "신규 랙 [" + newRackId + "]이 추가되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }


    // =====================================================
    // 7. 무작위 장애 발생
    // =====================================================

    @PostMapping("/api/admin/incidents/random")
    @ResponseBody
    public ResponseEntity<?> triggerRandomIncident(@RequestBody Map<String, Object> payload) {
        try {
            String requestedType = payload.get("type") == null
                    ? "랜덤 선택" : String.valueOf(payload.get("type"));
            Map<String, String> created = adminService.triggerRandomIncident(requestedType);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "[" + created.get("serverName") + "] 서버에 '" +
                            created.get("incidentType") + "' 장애가 발생했습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }

    // =====================================================
    // 8. 장애 담당자 배정
    // =====================================================

    @PostMapping("/api/engineer/assign")
    @ResponseBody
    public ResponseEntity<?> assignIncident(@RequestBody Map<String, Object> payload) {
        try {
            int incidentId = Integer.parseInt(String.valueOf(payload.get("incidentId")));
            int employeeId = Integer.parseInt(String.valueOf(payload.get("employeeId")));
            adminService.assignIncident(incidentId, employeeId);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "장애 #" + incidentId + " 담당 배정이 완료되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }

    // =====================================================
    // 9. 수리기사 작업 현황
    // =====================================================

    @GetMapping("/api/engineer/dashboard")
    @ResponseBody
    public ResponseEntity<?> getEngineerDashboard(
            @RequestParam(required = false) Integer employeeId) {

        Map<String, Object> result = new HashMap<>();

        List<Map<String, Object>> employees =
                jdbcTemplate.queryForList(
                        "SELECT EMPLOYEE_ID, NAME " +
                                "FROM EMPLOYEE ORDER BY EMPLOYEE_ID"
                );

        List<Map<String, Object>> openIncidents =
                jdbcTemplate.queryForList(
                        "SELECT I.INCIDENT_ID, " +
                                "       S.NAME AS SERVER_NAME, " +
                                "       S.RACK_ID, I.TYPE, I.STATUS " +
                                "FROM INCIDENT I " +
                                "JOIN SERVER S ON I.SERVER_ID = S.SERVER_ID " +
                                "WHERE I.STATUS = 'OPEN' " +
                                "ORDER BY I.INCIDENT_ID"
                );

        List<Map<String, Object>> progressIncidents =
                jdbcTemplate.queryForList(
                        "SELECT I.INCIDENT_ID, " +
                                "       I.ASSIGNEE_ID, " +
                                "       E.NAME AS ASSIGNEE_NAME, " +
                                "       S.NAME AS SERVER_NAME, " +
                                "       S.RACK_ID, I.TYPE, I.STATUS " +
                                "FROM INCIDENT I " +
                                "JOIN SERVER S ON I.SERVER_ID = S.SERVER_ID " +
                                "LEFT JOIN EMPLOYEE E " +
                                "       ON I.ASSIGNEE_ID = E.EMPLOYEE_ID " +
                                "WHERE I.STATUS = 'IN_PROGRESS' " +
                                "ORDER BY I.INCIDENT_ID"
                );

        result.put("employees", employees);
        result.put("openIncidents", openIncidents);
        result.put("progressIncidents", progressIncidents);

        // 기존 기사 화면과의 호환성을 위해 임시 유지
        result.put("resolvedHistory", getResolvedHistory());

        return ResponseEntity.ok(result);
    }


    // =====================================================
    // 10. 수리기사 추가
    // =====================================================

    @PostMapping("/api/engineer/employees")
    @ResponseBody
    public ResponseEntity<?> addEmployee(@RequestBody Map<String, Object> payload) {
        try {
            String name = String.valueOf(payload.getOrDefault("name", "")).trim();
            if (name.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "수리기사 이름을 입력해주세요."
                ));
            }
            adminService.addEmployee(name);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "수리기사 [" + name + "]가 등록되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }


    // =====================================================
    // 11. 수리 완료
    // =====================================================

    @PostMapping("/api/engineer/complete")
    @ResponseBody
    public ResponseEntity<?> completeRepair(@RequestBody Map<String, Object> payload) {
        try {
            int incidentId = Integer.parseInt(String.valueOf(payload.get("incidentId")));
            int employeeId = Integer.parseInt(String.valueOf(payload.get("employeeId")));
            String actionNote = String.valueOf(payload.get("actionNote")).trim();
            adminService.completeRepair(incidentId, employeeId, actionNote);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "장애 #" + incidentId +
                            " 수리 완료 및 서버 정상 복구가 완료되었습니다."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", extractOracleMessage(e)
            ));
        }
    }


    // =====================================================
    // 12. Oracle 오류 메시지 처리
    // =====================================================

    private String extractOracleMessage(Exception e) {

        Throwable cause = e;

        while (cause != null) {

            if (cause instanceof SQLException) {

                SQLException sqlEx = (SQLException) cause;

                String msg = sqlEx.getMessage();
                if (msg != null) {
                    // 사용자 정의 오류(-20000대)뿐 아니라 ORA-06550,
                    // PLS-00201 등 실제 Oracle 컴파일/호출 오류도 화면에 표시한다.
                    java.util.regex.Matcher matcher =
                            java.util.regex.Pattern.compile("ORA-\\d{5}:.*").matcher(msg);
                    if (matcher.find()) {
                        return matcher.group().split("\\n")[0].trim();
                    }
                }
                if (sqlEx.getErrorCode() != 0) {
                    return "Oracle 오류 코드 " + sqlEx.getErrorCode() + ": " + msg;
                }
            }

            cause = cause.getCause();
        }

        return "DB 처리 오류: " + e.getMessage();
    }
}