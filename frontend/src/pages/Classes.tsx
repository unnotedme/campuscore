import { Link } from "react-router-dom";
import { api, schedule, type Enrollment, type Section } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, Empty, Loading, PageHead } from "../components/ui";

export default function Classes() {
  const { user } = useAuth();
  const prof = user!.role === "PROFESSOR";
  const [rows] = useLoad<(Section | Enrollment)[]>(() => prof ? api.get<Section[]>("/teaching/sections") : api.get<Enrollment[]>("/enrollments"));
  const list = prof ? (rows as Section[] | null) ?? [] : ((rows as Enrollment[] | null) ?? []).filter((e) => e.status !== "DROPPED");
  return (
    <>
      <PageHead title={prof ? "Teaching" : "My classes"} subtitle={prof ? "Sections you teach, current and past" : "Your current and past classes"} />
      {!rows ? <Loading /> : list.length === 0 ? <Empty>No classes. {!prof && <Link to="/enrollment">Find a class to enroll in</Link>}</Empty> : (
        <ul className="grid g3" style={{ listStyle: "none", margin: 0, padding: 0 }}>
          {list.map((r) => {
            const id = prof ? (r as Section).id : (r as Enrollment).sectionId;
            const label = prof ? (r as Section).label : (r as Enrollment).sectionLabel;
            return (
              <li key={`${id}-${r.termCode}`}>
                <Link to={`/classes/${id}`} className="card class-card" style={{ height: "100%" }}>
                  <div className="row"><h2 className="grow">{label}</h2><span className="small muted">{r.termCode}</span></div>
                  <div style={{ marginTop: 4 }}>{r.courseTitle}</div>
                  <div className="small muted" style={{ margin: "6px 0 10px" }}>{schedule(r) || "Schedule TBA"} · {r.room}</div>
                  {prof ? <span className="small">{(r as Section).enrolled}/{(r as Section).capacity} enrolled · {(r as Section).waitlisted} waitlisted</span>
                    : <span className="row"><Badge value={(r as Enrollment).status} />{(r as Enrollment).grade && <Badge value={`Grade ${(r as Enrollment).grade}`} tone="grey" />}</span>}
                </Link>
              </li>);
          })}
        </ul>)}
    </>
  );
}
