import SwiftUI

private struct TourStep {
    let title: String
    let body: String
}

private let tourSteps: [TourStep] = [
    TourStep(title: "Hi, I'm Bloom!", body: "Welcome to BloomCode. I'll walk you through every tab. Tap Next, or Skip if you'd rather explore yourself."),
    TourStep(title: "Projects", body: "Home base. Create a project from a template, import a ZIP, or clone a repository from GitHub. Everything is stored on this device."),
    TourStep(title: "Code", body: "Open files from the file tree, edit with syntax highlighting, and use the symbol bar above the keyboard for brackets and quotes. Use the magnifier to find and replace."),
    TourStep(title: "Run and Preview", body: "Web pages open in an in-app preview. JavaScript files run right inside the app with JavaScriptCore. iOS cannot run Node.js, Python or a terminal."),
    TourStep(title: "Git", body: "See your changes, commit and push, or pull from GitHub. It works through the GitHub API, so there is no local .git folder."),
    TourStep(title: "Hub", body: "Sign in to GitHub to browse your repositories, clone them, watch Actions runs and see releases."),
    TourStep(title: "Settings", body: "Choose the theme, accent colour, editor font size, tab size, and the name and email used for commits."),
    TourStep(title: "You're ready!", body: "Create your first project and start coding. You can replay this tour from Settings."),
]

struct TutorialView: View {
    var onDone: () -> Void
    @State private var index = 0

    var body: some View {
        let last = index == tourSteps.count - 1
        let step = tourSteps[index]
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 24) {
                HStack {
                    Spacer()
                    Button("Skip") { onDone() }.foregroundColor(.white.opacity(0.85)).padding()
                }
                HStack(spacing: 5) {
                    ForEach(tourSteps.indices, id: \.self) { n in
                        Capsule().fill(n <= index ? bloomRainbow[n * (bloomRainbow.count - 1) / max(tourSteps.count - 1, 1)] : Color.white.opacity(0.15)).frame(height: 5)
                    }
                }
                .padding(.horizontal, 20)
                Spacer()
                Image("BloomLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 140, height: 140)
                    .clipShape(RoundedRectangle(cornerRadius: 32, style: .continuous))
                VStack(alignment: .leading, spacing: 10) {
                    Text(step.title).font(.title2.weight(.bold)).foregroundColor(.white)
                    Text(step.body).font(.body).foregroundColor(.white.opacity(0.8))
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.white.opacity(0.08))
                .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                .padding(.horizontal, 20)
                Text("\(index + 1) / \(tourSteps.count)").font(.footnote).foregroundColor(.white.opacity(0.6))
                Spacer()
                Button {
                    if last { onDone() } else { index += 1 }
                } label: {
                    Text(last ? "Start coding" : "Next").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(.white)
                .foregroundColor(.black)
                .padding(.horizontal, 20)
                .padding(.bottom, 30)
            }
        }
        .preferredColorScheme(.dark)
    }
}
