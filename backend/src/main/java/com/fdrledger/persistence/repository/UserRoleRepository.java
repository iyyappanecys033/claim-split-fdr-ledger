package com.fdrledger.persistence.repository;

import com.fdrledger.persistence.entity.UserRoleEntity;
import com.fdrledger.persistence.entity.UserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    @Query("SELECT r.name FROM UserRoleEntity ur JOIN RoleEntity r ON ur.roleId = r.id WHERE ur.userId = :userId AND ur.revokedAt IS NULL")
    List<String> findActiveRoleNamesByUserId(@Param("userId") Long userId);

    @Query(value = """
            SELECT DISTINCT p.code
            FROM user_roles ur
            JOIN role_permissions rp ON ur.role_id = rp.role_id
            JOIN permissions p ON rp.permission_id = p.id
            WHERE ur.user_id = :userId AND ur.revoked_at IS NULL
            """, nativeQuery = true)
    List<String> findActivePermissionCodesByUserId(@Param("userId") Long userId);
}
