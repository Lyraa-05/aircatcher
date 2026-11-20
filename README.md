# aircatcher
FYP Mobile App: point your phone at a plane, identify it from ADS-B data.

- `backend/`: FastAPI service. `POST /identify` fetches adsb.lol around the user, dead-reckons each
  aircraft, computes azimuth/elevation (WGS84 -> ECEF -> ENU), and ranks by angular error.
- `android/`: Kotlin + Compose app. Rotation vector gives the camera direction, Fused Location gives
  position, and it calls the backend.

