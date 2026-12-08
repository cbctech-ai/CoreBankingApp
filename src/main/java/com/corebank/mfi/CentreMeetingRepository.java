package com.corebank.mfi;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CentreMeetingRepository extends JpaRepository<CentreMeeting, String> {
    java.util.List<CentreMeeting> findByCentreIdOrderByMeetingDateDesc(String centreId);
}
