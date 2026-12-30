package com.simonrowe.brainwave;

/**
 * Who a play request comes from: a laptop a grown-up set up, or a child playing on one.
 *
 * @param childId the child, or null when only the laptop is signed in
 */
public record Player(String sessionId, String familyId, String childId, String deviceId) {

  static final String DEVICE_ROLE = "BRAINWAVE_DEVICE";
  static final String CHILD_ROLE = "BRAINWAVE_CHILD";

  String role() {
    return childId == null ? DEVICE_ROLE : CHILD_ROLE;
  }
}
