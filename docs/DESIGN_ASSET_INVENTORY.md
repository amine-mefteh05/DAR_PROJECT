# Design asset inventory

Images supplied for RESQNET in [`assets/images/`](../assets/images). Every file was opened and examined;
the originals are kept unchanged under their original names. Selected files are packaged as they are by
the console build (see the `<resources>` section of
[`resqnet-console/pom.xml`](../resqnet-console/pom.xml)); nothing is copied, re-encoded or cropped on disk.
All supplied images are versioned in the (private) repository, including those not used today, so that
they remain available for later choices.

Selection rule: an image is used only where it adds context or comprehension without competing with
operational data, never behind text and never as a stand-in for real information.

## Summary

| File | Size (px) | Ratio | Decision | Location |
|---|---|---|---|---|
| `emergency_operations.png` | 1221 × 747 | 1.63:1 | **Selected** | Sign-in screen |
| `city_emergency_map.png` | 1406 × 748 | 1.88:1 | Not used (design reference) | – |
| `fire_rescue.png` | 1184 × 744 | 1.59:1 | Not used | – |
| `incident_accident.png` | 560 × 372 | 1.51:1 | Not used | – |
| `incident_fire.png` | 1187 × 744 | 1.60:1 | Not used | – |
| `incident_flood.png` | 1192 × 741 | 1.61:1 | Not used | – |
| `operations_center.png` | 1079 × 607 | 1.78:1 | Not used (alternative for the sign-in screen) | – |
| `rescue_teams.png` | 1189 × 759 | 1.57:1 | Not used | – |

All files are 8-bit RGBA PNGs.

## Detail

### `emergency_operations.png`: selected

- **Content:** firefighters (helmets, "FIRE" jackets) and paramedics in red and orange working together on
  a casualty on a stretcher, next to a damaged red car; warm daylight, sharp, no regional branding.
- **Location:** sign-in screen, left column, under the statement of purpose.
- **Purpose:** shows in one picture what RESQNET coordinates: several services acting on one incident.
  The sign-in screen is the only screen without operational data, so the photograph competes with nothing.
- **Display:** natural aspect ratio (1.63:1), never cropped or stretched; scaled between 260 and 640 px
  wide to fit the column while leaving room for the text; 1 px border; caption *"Fire and medical crews
  working together at a road traffic collision."* At the 1200 × 760 minimum window it is shown at
  640 × 391 px.
- **Implementation:** packaged unchanged as `com/resqnet/console/images/emergency_operations.png`, loaded by
  `LoginView`. If the file is missing, the screen falls back to a typographic list of the three centers
  (no substitute image).
- **Considerations:** identifiable people (stock photograph); the repository is private and the image is
  used for the project demonstration only. The 1221 px source is sufficient up to 125 % display scaling;
  a 1600 px version would stay sharp on 200 % (4K) displays.

### `city_emergency_map.png`: not used, kept as a design reference

- **Content:** screenshot of a commercial dispatch product ("AWARE" live map): a street map of
  Louisville (USA) with a highlighted zone, unit icons, a unit pop-up and an incident panel with
  (fictitious) caller names and phone numbers.
- **Why not used:** it is another vendor's interface and branding; inside RESQNET it would look like a copy
  and would be confused with the real map. It also shows personal-data fields and a foreign city.
- **Influence on the design:** it confirms conventions adopted in RESQNET: a light, quiet basemap; incident
  details in a side panel; unit status available directly on the map.

### `fire_rescue.png`: not used

- **Content:** apartment building on fire, two firefighters on an aerial ladder platform.
- **Why not used:** its only fitting use would be a "fire" category illustration. In incident records a
  generic photograph could be mistaken for imagery of the actual incident, which is misleading in an
  emergency application. Its saturated orange and red would also dominate the interface, where red is
  reserved for critical information. Too intense for the sign-in screen.

### `incident_accident.png`: not used

- **Content:** road traffic collision, UK ambulance, paramedics in high-visibility jackets, a stretcher.
- **Why not used:** low resolution (560 × 372 px), too small for any location that needs more than 560 px
  without blur; UK-specific markings; same objection to category illustrations as above.

### `incident_fire.png`: not used

- **Content:** firefighting helicopter dropping red retardant on a wildfire.
- **Why not used:** wildfire with aerial means is outside RESQNET's urban civil-protection scenario; very
  saturated red; category illustrations are not used (see above).

### `incident_flood.png`: not used

- **Content:** rescuers in red dry suits wading through a flooded street, guiding an inflatable boat with
  evacuated residents.
- **Why not used:** identifiable disaster victims (privacy and dignity), probably a press-agency
  photograph (usage rights); category illustrations are not used.

### `operations_center.png`: not used (documented alternative)

- **Content:** an empty emergency operations center: video wall with maps and weather radar, rows of desks,
  "EMERGENCY OPERATIONS CENTER" signage and a county logo.
- **Why not used:** it shows a specific US county's center (signage and logo would have to be cropped out);
  the empty room says less about the mission than the field photograph. It remains a valid alternative for
  the sign-in screen if a cropped version without the signage is preferred (crop to the video wall and
  desks, about 1079 × 417 px, 2.6:1).

### `rescue_teams.png`: not used

- **Content:** a US ambulance ("Madison County EMS", "Paramedic") parked in front of trees.
- **Why not used:** foreign branding; it shows a vehicle rather than teams; no location in the interface
  where a photograph would add information to the team list, which is driven by live data.

## Missing assets and recommendations

Nothing was invented to replace missing imagery: screens without a suitable image use typography, icons
and data. If you want to provide more, these would genuinely help:

| Suggested file name | Description | Location | Ratio, size | Style |
|---|---|---|---|---|
| `login_civil_protection_tunis.jpg` | Tunisian civil protection crews or vehicles in Greater Tunis, working on an incident or ready at a station; no identifiable victims | Sign-in screen (would replace `emergency_operations.png` with a local image) | 3:2 landscape, at least 1600 × 1067 | Documentary photograph, natural daylight, no text or logos added |
| `empty_no_incidents.png` | Simple line drawing: a map pin with a check mark | Empty incident lists (Overview, Allocation) | 1:1, 256 × 256, transparent PNG | Single-colour line art, graphite `#4b4e52`, 2 px strokes, no text |
| `empty_no_results.png` | Line drawing: a magnifying glass over an empty list | Searches and filters with no result (Incidents, Teams) | 1:1, 256 × 256, transparent PNG | Same set as above |
| `empty_no_requests.png` | Line drawing: two hands or two buildings linked by a line | No pending mutual-aid request (Coordination centers) | 1:1, 256 × 256, transparent PNG | Same set as above |
| `resqnet_mark.svg` (+ `resqnet_mark_512.png`) | Professionally drawn version of the RESQNET mark (square with an open cross of four arms) | Window icon, navigation rail, sign-in screen (currently drawn in code by `Logo.java`) | 1:1, vector + 512 × 512 transparent PNG | Monochrome; one dark and one light version |

The repository is private: the supplied images are kept for the project demonstration. If the project
were ever published, the licence of each image would have to be confirmed first.
