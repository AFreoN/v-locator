> **Note:** This is the original product brief the app was built from. Some details changed in
> the implementation: for example, the app shows coordinates with an "Open in maps app" button instead
> of an in-app map, so it needs no internet permission. The [README](../README.md) describes how the
> app actually works.

# SMS-Based On-Demand Location Sharing

## Product Overview

Build a lightweight, privacy-focused Android application that allows mutually authorized users to request and view each other's current location on demand using SMS. The application should function without a dedicated backend, user accounts, cloud storage, or an internet connection for location exchange.

The product is intended for occasional location checks between trusted individuals, not continuous tracking. Once two devices are paired and location sharing is explicitly authorized, either user can request a location snapshot without requiring the other user to manually approve each request.

## Core User Flow

1. Both users install the application and pair their devices through a simple, mutually approved pairing process.
2. Each user grants the necessary permissions and explicitly authorizes the paired device to request their location.
3. User A selects User B from the paired devices list and requests their current location.
4. Phone A sends a secure location request to Phone B via SMS.
5. Phone B automatically verifies the request, obtains a fresh location snapshot, and returns it via SMS without manual intervention.
6. Phone A verifies the response and displays the received location on a map, including the time of the location fix and its estimated accuracy.
7. The request is complete. No ongoing location tracking is performed.

The same workflow should work in either direction.

## Functional Requirements

### Device Pairing and Authorization

- Support pairing with multiple trusted devices, each with a recognizable display name and phone number.
- Require explicit consent from the device owner before enabling automatic location responses.
- Allow users to independently enable, disable, or revoke location-sharing authorization for each paired device at any time.
- Reject requests from unauthorized devices, even if they originate from a familiar phone number.

### On-Demand Location Requests

- Provide a simple, single-action way to request a paired device's current location.
- Automatically process valid incoming requests, including when the receiving application is not open or the device screen is locked, wherever Android permits.
- Obtain a fresh location fix whenever possible rather than silently returning an outdated location.
- Include coordinates, location timestamp, and estimated accuracy in each successful response.
- Associate each response with its originating request.
- Avoid continuous GPS polling, persistent tracking sessions, and unnecessary background activity.
- Limit excessive requests to protect battery life, privacy, and SMS allowances.

### Location Visualization

- Display the received location as a marker on a map with an accuracy indicator.
- Clearly distinguish the time the location was obtained from the time the response was received.
- Show the most recently received snapshot for each paired device, clearly labeled with its age.
- Never represent a historical snapshot as a live location.
- Support offline map viewing where map data is available. If map data is unavailable, still display the coordinates, timestamp, and accuracy.

### Request Status and Failure Handling

- Communicate request states clearly: sending, awaiting response, location received, timed out, or failed.
- Handle unavailable location services, insufficient permissions, unavailable GPS fixes, SMS failures, delayed responses, and inaccessible target devices gracefully.
- If a cached location is returned as a fallback, explicitly identify it as cached and show its age.
- Do not silently retry indefinitely or generate uncontrolled SMS traffic.
- Provide a clear setup and permission status so users can identify conditions that prevent automatic responses.

## Privacy and Security Requirements

- Authenticate and encrypt application-generated location requests and responses end to end.
- Protect against forged messages, replayed requests, and unauthorized disclosure of location information.
- Store pairing credentials and sensitive information securely on the device.
- Keep location information local to the participating devices; do not upload it to a remote service.
- Provide users with visible, understandable records of incoming location requests and automatic responses.
- Make active sharing authorization easy to inspect and revoke. Do not bypass operating-system permission controls or conceal location access from the device owner.
- Do not collect telemetry, advertising identifiers, or unnecessary personal information.
- Allow users to clear locally stored location snapshots and request history.

## User Experience

The application should have a minimal, responsive interface centered on three primary activities:

- **Paired devices:** View, add, manage, and remove trusted devices.
- **Locate:** Request a location snapshot and view the latest result on a map.
- **Settings and activity:** Manage permissions, sharing authorization, request history, and privacy preferences.

Initial setup should explain what automatic location sharing means, when SMS charges may apply, and how to stop sharing. Routine requests should not require additional interaction on the authorized receiving device.

## Non-Functional Requirements

- **Backend-free:** No dedicated application server, remote database, signaling service, or mandatory account registration.
- **Internet-independent transport:** Location requests and responses must work over cellular SMS without mobile data or Wi-Fi. Carrier SMS infrastructure is an accepted dependency.
- **Battery efficient:** Minimal idle resource consumption; location acquisition should occur primarily in response to authorized requests.
- **SMS efficient:** Target one SMS request and one SMS response per successful location lookup, where secure payload size permits.
- **Reliable:** Handle delayed, duplicated, malformed, and out-of-order messages without disclosing location to unauthorized parties or confusing request results.
- **Lightweight:** Minimize application size, unnecessary dependencies, and operational complexity.
- **Transparent:** Clearly communicate permission, connectivity, accuracy, freshness, and availability limitations.

## MVP Scope

- Android application.
- Mutually authorized device pairing and management.
- Secure SMS-based location request and response exchange.
- Automatic on-demand location acquisition and response where permitted by the OS.
- Map-based snapshot visualization with timestamp and accuracy.
- Last-known snapshot display, request status, and basic activity history.
- Permission management, revocation, and graceful failure handling.

## Out of Scope

- Continuous or real-time location streaming.
- Automatic periodic tracking, geofencing, and movement history analytics.
- Centralized accounts, cloud synchronization, or location databases.
- Social features, advertisements, and subscriptions.
- iOS support for the initial release.

## Platform Constraints

Android SMS and background location permissions, device manufacturer battery-management policies, and application distribution restrictions may affect availability. Google Play distribution may require an approved SMS-permission use case. The initial MVP may be distributed directly for personal testing, subject to OS and installer restrictions.

The application must not promise guaranteed responses when a device is offline, powered off, force-stopped, missing required permissions, unable to obtain a location fix, or otherwise restricted by the operating system. SMS delivery times and carrier charges are outside the application's control.

## Acceptance Criteria

The MVP is successful when two explicitly paired Android devices can exchange a current location snapshot using SMS while mobile data and Wi-Fi are disabled, without requiring manual approval on the receiving device for each request. The requesting user can inspect the resulting location, timestamp, and accuracy. Unauthorized and replayed requests are rejected, revoked devices can no longer obtain locations, and failures or stale data are clearly communicated.

The intended outcome is a small, dependable, consent-based location-sharing utility with no dedicated backend and no continuous tracking. Implementation architecture, frameworks, libraries, and protocol details are deliberately left open to the implementing developer or coding agent.
