import type { Metadata } from "next";
import Link from "next/link";
import { siteConfig } from "@/lib/config";
import { getMessages } from "@/lib/i18n";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
  const { t } = await getMessages();
  return { title: t.meta.downloadTitle, description: t.download.lead };
}

export default async function DownloadPage() {
  const { t } = await getMessages();
  const d = t.download;
  const apk = siteConfig.androidUrl;
  return (
    <>
      <section className="page-hero" aria-labelledby="download-title">
        <div className="wrap">
          <div className="page-hero-copy">
            <p className="eyebrow">{d.eyebrow}</p>
            <h1 id="download-title">{d.title}</h1>
            <p className="lead">{d.lead}</p>
            <div className="row">
              {apk ? (
                <a className="btn btn-accent" href={apk} download>{d.button}</a>
              ) : (
                <p className="muted">{d.soon}</p>
              )}
              {siteConfig.appUrl && <a className="btn btn-primary" href={siteConfig.appUrl}>{d.openWeb}</a>}
            </div>
            <p className="small muted">{d.requirements}</p>
          </div>
        </div>
      </section>

      <section className="band" aria-labelledby="download-steps">
        <div className="wrap">
          <div className="section-head"><h2 id="download-steps">{d.stepsTitle}</h2></div>
          <ol className="steps">
            <li><h3>{d.s1Title}</h3><p>{d.s1Text}</p></li>
            <li><h3>{d.s2Title}</h3><p>{d.s2Text}</p></li>
            <li><h3>{d.s3Title}</h3><p>{d.s3Text}</p></li>
            <li><h3>{d.s4Title}</h3><p>{d.s4Text}</p></li>
          </ol>
        </div>
      </section>

      <section className="band band-alt" aria-labelledby="download-help">
        <div className="wrap split">
          <div className="panel">
            <h2 id="download-safe">{d.safeTitle}</h2>
            <p>{d.safeText}</p>
          </div>
          <div className="panel">
            <h2 id="download-help">{d.helpTitle}</h2>
            <p>{d.helpText}</p>
            <div className="row"><Link className="btn btn-primary" href="/service-client">{d.helpCta}</Link></div>
          </div>
        </div>
      </section>
    </>
  );
}
