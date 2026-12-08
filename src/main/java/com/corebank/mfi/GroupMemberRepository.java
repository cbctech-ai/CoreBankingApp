package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
    java.util.List<GroupMember> findByGroupIdAndActiveTrue(String groupId);
    java.util.List<GroupMember> findByCustomerIdAndActiveTrue(String customerId);
    java.util.List<GroupMember> findByGroupId(String groupId);
}
