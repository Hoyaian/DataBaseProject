package Server.Admin.repository;

import Server.Admin.domain.Server;
import java.util.List;
import java.util.Optional;

public interface ServerRepository {
    Server save(Server server);                   // 서버 등록
    Optional<Server> findById(Long serverId);     // ID로 서버 조회
    Optional<Server> findByIpAddress(String ipAddress); // IP로 서버 조회[cite: 2]
    List<Server> findAll();                       // 전체 서버 목록 조회
}