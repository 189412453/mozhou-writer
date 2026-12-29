#!/usr/bin/env python3
import pathlib,subprocess,urllib.request,os
from build import ROOT,TOOL,tools
bt,android,ecj=tools()
jar=TOOL/'json-20240303.jar'
if not jar.exists():urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar',jar)
out=ROOT/'build/tests';out.mkdir(parents=True,exist_ok=True)
src=ROOT/'app/src/main/java/cn/mozhou/writer'
subprocess.run(['java','-jar',str(ecj),'-8','-encoding','UTF-8','-warn:none','-cp',str(jar),'-d',str(out),str(src/'Book.java'),str(src/'Engine.java'),str(src/'FullBookReview.java'),str(src/'EpubExport.java'),str(src/'CoverLayout.java'),str(ROOT/'tests/CoverLayoutTest.java'),str(ROOT/'tests/ReferenceEvidenceTest.java'),str(src/'ChapterMemory.java'),str(src/'ReferenceBook.java'),str(src/'ReferenceAnalysis.java'),str(src/'Credentials.java'),str(src/'ApiErrors.java'),str(src/'ApiRequest.java'),str(src/'Api.java'),str(src/'StreamReply.java'),str(src/'JsonOutput.java'),str(src/'LiveProgress.java'),str(src/'RootPowerScript.java'),str(src/'ChapterCatalog.java'),str(src/'BalanceRequest.java'),str(src/'BalanceSnapshot.java'),str(src/'CallerIdentity.java'),str(src/'BalanceClient.java'),str(ROOT/'tests/TransportTest.java'),str(ROOT/'tests/EngineTest.java'),str(ROOT/'tests/FeatureTest.java'),str(ROOT/'tests/ReferenceBoundaryTest.java'),str(ROOT/'tests/StreamingRuntimeTest.java'),str(ROOT/'tests/SchemaRecoveryTest.java'),str(ROOT/'tests/StreamLimitsTest.java'),str(ROOT/'tests/TruncationCatalogTest.java'),str(ROOT/'tests/BalanceTest.java'),str(ROOT/'tests/SegmentRecoveryTest.java'),str(ROOT/'tests/ReviewFormatTest.java'),str(ROOT/'tests/MemoryRecoveryTest.java'),str(ROOT/'tests/AuditRecoveryTest.java'),str(ROOT/'tests/FullReviewEpubTest.java')],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.EngineTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.FeatureTest'],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.TransportTest'],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.ReferenceBoundaryTest'],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.StreamingRuntimeTest'],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.SchemaRecoveryTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.StreamLimitsTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.TruncationCatalogTest'],check=True)
subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.BalanceTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.SegmentRecoveryTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.ReviewFormatTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.MemoryRecoveryTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.AuditRecoveryTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.FullReviewEpubTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.CoverLayoutTest'],check=True)

subprocess.run(['java','-ea','-cp',os.pathsep.join([str(out),str(jar)]),'cn.mozhou.writer.ReferenceEvidenceTest'],check=True)
