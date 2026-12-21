AEROCOCKPIT AFM DIGITIZATION DATASET

Source: P.180 AVANTI II AIRPLANE FLIGHT MANUAL supplied by the user.
Applicable engine/configuration in this dataset: PT6A-66B, Supplement 15 Rev. 4 (09 Mar 2015), serial range stated by the supplement 1105-2999.
Initial aircraft serials configured for this dataset: 2248 and 2249.

Implemented chart families:
1) Supplement 15 Figure 5/1, PDF page 828: Maximum Takeoff Weight - Flaps MID (Landing Gear DOWN).
   Inputs: pressure altitude (ft), SAT (deg C). Output: maximum takeoff weight (lb).
2) Supplement 15 Figure 25, PDF page 848: One Engine Inoperative Service Ceiling - Flaps Retracted.
   Inputs: SAT (deg C), aircraft weight (lb). Output: OEI service ceiling pressure altitude (ft).
   The chart itself refers lower weights to basic AFM Figure 5-33; this implementation does not extrapolate below its displayed weight range.

Interpolation method:
- Piecewise linear interpolation between adjacent digitized points on a curve.
- Linear interpolation between adjacent condition curves.
- No extrapolation beyond digitized curve domains.

IMPORTANT DATA QUALITY NOTE:
The values are manually digitized from the scanned AFM chart images and calibrated against the printed axes. They are chart-read auxiliary values, not manufacturer tabular data. They are approximate to the graphical resolution and must be checked against the original AFM chart and all applicable limitations. No values are inferred outside the plotted chart range.

Not yet included as numeric calculation datasets in this initial engine build:
- Figure 6 takeoff ground run / takeoff distance
- Figure 7 accelerate-and-go
- Figure 8 accelerate-and-stop
- Figure 12 OEI takeoff climb torque
- Figure 13 OEI takeoff climb
- Figure 21 OEI en-route climb/descent torque
- Figure 23 OEI en-route rate of climb/descent
- Figure 24 OEI en-route gradient of climb/descent
- Landing figures 5-69/5-70 and 60/61
These figures remain available as source images in the Performance section; they are not yet exposed as calculated outputs.
