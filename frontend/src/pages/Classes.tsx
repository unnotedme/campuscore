import { Link } from "react-router-dom";
import { api, schedule, type Enrollment, type Section } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, Empty } from "../components/ui";

export default function Classes() {
  const { user } = useAuth();
  const prof = user!.role === "PROFESSOR";
  const [rows] = useLoad<(Section | Enrollment)[]>(() => prof ? api.get<Section[]>("/teaching/sections") : api.get<Enrollment[]>("/enrollments"));
  const list = prof ? (rows as Section[] | null) ?? [] : ((rows as Enrollment[] | null) ?? []).filter((e) => e.status !== "DROPPED");
  return (
    <>
      <div className="pagehead"><h1>{prof ? "Teaching" : "My classes"}</h1></div>
      <div className="grid g3">
        {list.length === 0 && <Empty>No classes.</Empty>}
        {list.map((r) => {
          const id = prof ? (r as Section).id : (r as Enrollment).sectionId;
          const label = prof ? (r as Section).label : (r as Enrollment).sectionLabel;
          return (
            <Link key={`${id}-${r.termCode}`} to={`/classes/${id}`} className="card" style={{ color: "inherit", textDecoration: "none" }}>
              <div className="row"><b className="grow">{label}</b><span className="small muted">{r.termCode}</span></div>
              <div>{r.courseTitle}</div>
              <div className="small muted" style={{ margin: "6px 0" }}>{schedule(r)} · {r.room}</div>
              {prof ? <span className="small">{(r as Section).enrolled}/{(r as Section).capacity} enrolled</span>
                : <><Badge value={(r as Enrollment).status} /> {(r as Enrollment).grade && <Badge value={`Grade ${(r as Enrollment).grade}`} tone="grey" />}</>}
            </Link>);
        })}
      </div>
    </>
  );
}
