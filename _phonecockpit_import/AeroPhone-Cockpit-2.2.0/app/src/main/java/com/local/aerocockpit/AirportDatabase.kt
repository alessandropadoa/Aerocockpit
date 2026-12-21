package com.local.aerocockpit

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Local, offline airport/runway cache sourced from OurAirports public-domain CSV exports. */
class AirportDatabase(context: Context) : SQLiteOpenHelper(context, "airport_database.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE airports(
            ident TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT, latitude REAL, longitude REAL,
            elevation_ft REAL, iso_country TEXT, municipality TEXT, iata_code TEXT, gps_code TEXT,
            local_code TEXT, scheduled_service TEXT, closed TEXT)""")
        db.execSQL("""CREATE TABLE runways(
            id INTEGER PRIMARY KEY, airport_ident TEXT, length_ft REAL, width_ft REAL, surface TEXT,
            lighted TEXT, closed TEXT, le_ident TEXT, le_heading_true REAL, he_ident TEXT,
            he_heading_true REAL, le_elevation_ft REAL, he_elevation_ft REAL)""")
        db.execSQL("CREATE INDEX idx_airports_name ON airports(name)")
        db.execSQL("CREATE INDEX idx_airports_iata ON airports(iata_code)")
        db.execSQL("CREATE INDEX idx_runways_airport ON runways(airport_ident)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    data class Airport(val ident:String,val name:String,val type:String,val latitude:Double?,val longitude:Double?,val elevation:Double?,val country:String,val municipality:String,val iata:String,val gps:String,val local:String,val scheduled:String,val closed:String)
    data class Runway(val length:Double?,val width:Double?,val surface:String,val lighted:String,val closed:String,val lowEnd:String,val lowTrue:Double?,val highEnd:String,val highTrue:Double?,val lowElevation:Double?,val highElevation:Double?)

    fun airportCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM airports", null).use { if(it.moveToFirst()) it.getInt(0) else 0 }
    fun runwayCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM runways", null).use { if(it.moveToFirst()) it.getInt(0) else 0 }
    fun lastUpdated(context: Context): String = context.getSharedPreferences("airport_db", Context.MODE_PRIVATE).getString("updated", "Mai scaricato") ?: "Mai scaricato"

    fun search(query: String, limit: Int = 100): List<Airport> {
        val db=readableDatabase
        val q=query.trim().uppercase(Locale.ROOT)
        val c=if(q.isEmpty()) db.rawQuery("SELECT * FROM airports ORDER BY name LIMIT ?", arrayOf(limit.toString()))
        else db.rawQuery("SELECT * FROM airports WHERE UPPER(ident)=? OR UPPER(iata_code)=? OR UPPER(gps_code)=? OR UPPER(local_code)=? OR UPPER(name) LIKE ? OR UPPER(municipality) LIKE ? ORDER BY CASE WHEN UPPER(ident)=? THEN 0 WHEN UPPER(iata_code)=? THEN 1 ELSE 2 END, name LIMIT ?", arrayOf(q,q,q,q,"%$q%","%$q%",q,q,limit.toString()))
        val out= mutableListOf<Airport>()
        c.use { while(it.moveToNext()) out.add(Airport(it.getString(0)?:"",it.getString(1)?:"",it.getString(2)?:"",it.getNullableDouble(3),it.getNullableDouble(4),it.getNullableDouble(5),it.getString(6)?:"",it.getString(7)?:"",it.getString(8)?:"",it.getString(9)?:"",it.getString(10)?:"",it.getString(11)?:"",it.getString(12)?:"")) }
        return out
    }
    fun runways(ident:String):List<Runway> {
        val out= mutableListOf<Runway>()
        readableDatabase.rawQuery("SELECT length_ft,width_ft,surface,lighted,closed,le_ident,le_heading_true,he_ident,he_heading_true,le_elevation_ft,he_elevation_ft FROM runways WHERE airport_ident=? ORDER BY length_ft DESC", arrayOf(ident)).use { c ->
            while(c.moveToNext()) out.add(Runway(c.getNullableDouble(0),c.getNullableDouble(1),c.getString(2)?:"",c.getString(3)?:"",c.getString(4)?:"",c.getString(5)?:"",c.getNullableDouble(6),c.getString(7)?:"",c.getNullableDouble(8),c.getNullableDouble(9),c.getNullableDouble(10)))
        }
        return out
    }

    fun refresh(onProgress:(String)->Unit) {
        val airportsUrl="https://davidmegginson.github.io/ourairports-data/airports.csv"
        val runwaysUrl="https://davidmegginson.github.io/ourairports-data/runways.csv"
        val db=writableDatabase
        db.beginTransaction()
        try {
            onProgress("Download elenco aeroporti…")
            val acsv=openCsv(airportsUrl)
            val ah=acsv.readLine()?.split(",")?.mapIndexed { i,s -> s.trim().removePrefix("\uFEFF") to i }?.toMap() ?: error("Header airports.csv mancante")
            db.delete("airports",null,null)
            var n=0
            acsv.use { reader ->
                var line:String?
                while(reader.readLine().also { line=it }!=null) {
                    val f=parseCsv(line!!); if(f.size<ah.size) continue
                    val ident=f.getOrNull(ah["ident"]?:-1).orEmpty().trim(); if(ident.isEmpty()) continue
                    val v=ContentValues().apply {
                        put("ident",ident); put("name",f.value(ah,"name")); put("type",f.value(ah,"type")); put("latitude",f.double(ah,"latitude_deg")); put("longitude",f.double(ah,"longitude_deg")); put("elevation_ft",f.double(ah,"elevation_ft")); put("iso_country",f.value(ah,"iso_country")); put("municipality",f.value(ah,"municipality")); put("iata_code",f.value(ah,"iata_code")); put("gps_code",f.value(ah,"gps_code")); put("local_code",f.value(ah,"local_code")); put("scheduled_service",f.value(ah,"scheduled_service")); put("closed",f.value(ah,"closed"))
                    }
                    db.insertWithOnConflict("airports",null,v,SQLiteDatabase.CONFLICT_REPLACE); n++
                    if(n%5000==0) onProgress("Importati $n aeroporti…")
                }
            }
            onProgress("Download e importazione piste…")
            val rcsv=openCsv(runwaysUrl)
            val rh=rcsv.readLine()?.split(",")?.mapIndexed { i,s -> s.trim().removePrefix("\uFEFF") to i }?.toMap() ?: error("Header runways.csv mancante")
            db.delete("runways",null,null)
            var rn=0
            rcsv.use { reader ->
                var line:String?
                while(reader.readLine().also { line=it }!=null) {
                    val f=parseCsv(line!!); if(f.size<rh.size) continue
                    val id=f.value(rh,"id").toLongOrNull() ?: continue
                    val v=ContentValues().apply {
                        put("id",id); put("airport_ident",f.value(rh,"airport_ident")); put("length_ft",f.double(rh,"length_ft")); put("width_ft",f.double(rh,"width_ft")); put("surface",f.value(rh,"surface")); put("lighted",f.value(rh,"lighted")); put("closed",f.value(rh,"closed")); put("le_ident",f.value(rh,"le_ident")); put("le_heading_true",f.double(rh,"le_heading_degT")); put("he_ident",f.value(rh,"he_ident")); put("he_heading_true",f.double(rh,"he_heading_degT")); put("le_elevation_ft",f.double(rh,"le_elevation_ft")); put("he_elevation_ft",f.double(rh,"he_elevation_ft"))
                    }
                    db.insertWithOnConflict("runways",null,v,SQLiteDatabase.CONFLICT_REPLACE); rn++
                    if(rn%5000==0) onProgress("Importate $rn piste…")
                }
            }
            db.setTransactionSuccessful()
            onProgress("Completato: $n aeroporti e $rn superfici.")
        } finally { db.endTransaction() }
    }

    private fun openCsv(address:String):BufferedReader {
        val conn=URL(address).openConnection() as HttpURLConnection
        conn.connectTimeout=30000; conn.readTimeout=60000; conn.setRequestProperty("User-Agent","AeroPhoneCockpit/2.2.0")
        if(conn.responseCode !in 200..299) throw IllegalStateException("Download non riuscito: HTTP ${conn.responseCode}")
        return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8), 128*1024)
    }
    private fun parseCsv(line:String):List<String> {
        val out=ArrayList<String>(); val cell=StringBuilder(); var quoted=false; var i=0
        while(i<line.length) { val ch=line[i]; when { ch=='"' && quoted && i+1<line.length && line[i+1]=='"' -> { cell.append('"'); i++ }; ch=='"' -> quoted=!quoted; ch==',' && !quoted -> { out.add(cell.toString()); cell.setLength(0) }; else -> cell.append(ch) }; i++ }
        out.add(cell.toString()); return out
    }
    private fun List<String>.value(h:Map<String,Int>,key:String):String = getOrNull(h[key] ?: -1)?.trim().orEmpty()
    private fun List<String>.double(h:Map<String,Int>,key:String):Double? = value(h,key).toDoubleOrNull()
    private fun android.database.Cursor.getNullableDouble(i:Int):Double? = if(isNull(i)) null else getDouble(i)
}
